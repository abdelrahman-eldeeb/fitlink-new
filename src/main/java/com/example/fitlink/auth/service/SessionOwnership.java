package com.example.fitlink.auth.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.UserRole;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Resolves whose profile the caller is actually acting as.
 *
 * <h2>The hole this closes</h2>
 * {@link com.example.fitlink.auth.web.OwnershipGuard} pins owner ids found in
 * the URL, and it reads nothing else — not a request body, not a query
 * parameter. An endpoint that takes the owner as a field therefore has no
 * ownership check at all, however well guarded its path looks.
 *
 * <p>{@code POST /api/classes/{id}/registrations} was the worst of them. The
 * path names only the class, and the class has to stay open — a client with no
 * relationship to it yet is exactly who registers. The client came from
 * {@code request.clientProfileId()}, so anyone signed in could register a
 * stranger and, with a card or credit payment method, charge them for it.
 *
 * <h2>Claimed, then checked</h2>
 * The id is still accepted, because the app already sends it and dropping it
 * would be a breaking change for no security gain. It is treated as a claim to
 * verify rather than an instruction to follow: a claim that disagrees with the
 * session is refused, and a request that omits it gets the session's own
 * profile.
 *
 * <p>Refusals are {@link ResourceNotFoundException} — 404, not 403 — for the
 * same reason the guard uses it. "That profile exists but is not yours"
 * confirms the id is real, which is what someone walking through numbers wants
 * to learn.
 */
@Component
@RequiredArgsConstructor
public class SessionOwnership {

    private final ClientProfileRepository clientProfileRepository;
    private final CoachProfileRepository coachProfileRepository;

    /**
     * The caller's own client profile id, refusing any other.
     *
     * @param claimed the id the request asked to act as; null to just resolve
     *                the session's own
     * @return the id to act as — always the session's, except for an admin
     */
    public Long requireOwnClientProfile(Long claimed) {
        AuthenticatedUser me = current();
        // Admins already bypass every ownership rule in the guard; making this
        // one stricter would only mean the two disagree about what an admin is.
        if (me.isAdmin()) return claimed;

        if (me.role() != UserRole.CLIENT) {
            // A coach or gym manager has no client profile to act as. They can
            // still reach client data by relationship elsewhere; acting *as* a
            // client is a different thing and is never allowed.
            throw new ResourceNotFoundException("Not found.");
        }
        Long mine = clientProfileRepository.findByUserId(me.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Not found."))
                .getId();
        return verify(claimed, mine);
    }

    /**
     * The caller's own <em>user</em> id, for the handful of endpoints that key
     * on the account rather than on a client or coach profile — the fitness
     * connections are the ones that matter, since a connection belongs to the
     * account and not to either profile.
     */
    public Long requireOwnUserId(Long claimed) {
        AuthenticatedUser me = current();
        if (me.isAdmin()) return claimed;
        return verify(claimed, me.userId());
    }

    /** The same for a coach acting on their own behalf. */
    public Long requireOwnCoachProfile(Long claimed) {
        AuthenticatedUser me = current();
        if (me.isAdmin()) return claimed;

        if (me.role() != UserRole.COACH) {
            throw new ResourceNotFoundException("Not found.");
        }
        Long mine = coachProfileRepository.findByUserId(me.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Not found."))
                .getId();
        return verify(claimed, mine);
    }

    /**
     * Which side of a booking the caller is, and the profile id to act with.
     *
     * @param role      always {@link UserRole#CLIENT} or {@link UserRole#COACH},
     *                  except for an admin, where it is whatever was claimed
     * @param profileId the matching client- or coach-profile id
     */
    public record Party(UserRole role, Long profileId) {}

    /**
     * Resolves the caller's own side of a booking, for endpoints where either
     * party may act.
     *
     * <h2>Why a claimed role is worse than a claimed id</h2>
     * The reschedule endpoints took {@code approverProfileId} <em>and</em>
     * {@code approverRole}, and checked only that the pair was internally
     * consistent with the booking — that the id named the booking's client
     * when the role said CLIENT. Both halves came from the caller, so the
     * check could be satisfied by anyone who knew the other party's profile
     * id, which is a number on the booking they are already looking at.
     *
     * <p>That let the requester approve their own request while appearing to
     * be the other side: a coach proposes a move, then calls approve with
     * {@code approverRole=CLIENT} and the client's real id. It passes
     * {@code requireParty} (the id genuinely is the booking's client) and
     * passes the "not your own request" test (the declared role differs from
     * the requester's), so the coach reschedules — and on the approve path,
     * charges — a client who never agreed to anything.
     *
     * <p>The role now comes from the session and the claimed one is ignored.
     * The id is still verified rather than dropped, so a mismatch is refused
     * instead of silently acting as someone else.
     *
     * @param claimedProfileId the id the request asked to act as, or null
     */
    public Party requireOwnParty(Long claimedProfileId) {
        AuthenticatedUser me = current();
        // Admins keep explicit addressing, the same bypass they have in the
        // guard. Nothing in the app drives these endpoints as an admin; the
        // alternative is an admin action that cannot be expressed at all.
        if (me.isAdmin()) return new Party(null, claimedProfileId);

        return switch (me.role()) {
            case CLIENT -> new Party(UserRole.CLIENT, requireOwnClientProfile(claimedProfileId));
            case COACH  -> new Party(UserRole.COACH,  requireOwnCoachProfile(claimedProfileId));
            // A gym manager is not a party to a one-on-one booking.
            default -> throw new ResourceNotFoundException("Not found.");
        };
    }

    /** An absent claim means "me"; a present one has to agree. */
    private Long verify(Long claimed, Long mine) {
        if (claimed != null && !claimed.equals(mine)) {
            throw new ResourceNotFoundException("Not found.");
        }
        return mine;
    }

    /**
     * Read from the security context rather than taken as an argument, so a
     * caller cannot pass the wrong one — which is the entire class of bug this
     * exists to prevent.
     */
    /** The signed-in account; refuses (404) when there is none. */
    public AuthenticatedUser current() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !(authentication.getPrincipal() instanceof AuthenticatedUser me)) {
            // Deny by default means this should be unreachable. If it is ever
            // reached, the endpoint lost its authentication requirement and
            // refusing is the only safe reading.
            throw new ResourceNotFoundException("Not found.");
        }
        return me;
    }
}
