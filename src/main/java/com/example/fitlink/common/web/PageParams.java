package com.example.fitlink.common.web;

import com.example.fitlink.common.exception.BadRequestException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * A bounded window over a list endpoint.
 *
 * <p>HANDOFF §0.2a 11. Fifty-six controllers, four references to
 * {@code Pageable}: every list endpoint returned its entire result set. Most are
 * bounded by the world — a gym's classes this week, a coach's open slots, the
 * things currently pending — and are fine. A handful are not: a user's
 * notifications, a client's booking history, a coach's ratings. Those grow
 * monotonically for as long as the account exists and nothing ever prunes them,
 * so the response gets bigger every week until one day it is the reason a page
 * will not load.
 *
 * <h2>The shape chosen, and why</h2>
 * {@code page} and {@code size} are optional, the response stays a plain JSON
 * array, and a caller that sends neither gets the newest {@link #DEFAULT_SIZE}.
 * So:
 *
 * <ul>
 *   <li><b>Nothing in the frontend has to change</b>, and the call surface
 *       (§6s) is untouched — same path, same method, same array.</li>
 *   <li><b>The bound is real anyway</b>, because it applies by default rather
 *       than only when a caller opts in. Pagination nobody uses bounds nothing,
 *       which is the trap in adding optional paging and calling it done.</li>
 * </ul>
 *
 * <p>The trade is honest and worth stating: a client that wants the 201st
 * notification must now ask for page 1. Every one of these endpoints is ordered
 * newest-first, so the default window is the part anybody actually looks at.
 *
 * <h2>Why not Spring's own argument resolver</h2>
 * {@code @PageableDefault} would do most of this, but it answers an unparseable
 * or absurd {@code size} by quietly substituting a default. A caller asking for
 * a million rows has made a mistake and should be told (§0.2a 7's distinction),
 * not silently given twenty.
 */
public record PageParams(int page, int size) {

    /** Generous enough that no current screen notices, small enough to bound. */
    public static final int DEFAULT_SIZE = 200;

    /** Above this, the caller is asking for the whole table again. */
    public static final int MAX_SIZE = 500;

    /**
     * Builds a window from the raw query parameters, either of which may be null.
     *
     * @throws BadRequestException if the caller asked for something impossible
     */
    public static PageParams of(Integer page, Integer size) {
        int resolvedPage = page == null ? 0 : page;
        int resolvedSize = size == null ? DEFAULT_SIZE : size;
        if (resolvedPage < 0) {
            throw new BadRequestException("page cannot be negative.");
        }
        if (resolvedSize < 1) {
            throw new BadRequestException("size must be at least 1.");
        }
        if (resolvedSize > MAX_SIZE) {
            throw new BadRequestException("size cannot exceed " + MAX_SIZE + ".");
        }
        return new PageParams(resolvedPage, resolvedSize);
    }

    public Pageable toPageable() {
        return PageRequest.of(page, size);
    }
}
