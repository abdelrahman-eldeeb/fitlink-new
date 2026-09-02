package com.example.fitlink.common.idempotency;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * The four database operations behind idempotency, each in a transaction of its
 * own.
 *
 * <h2>Why they are separate transactions, and separate from the work</h2>
 * The claim has to be <b>committed before the handler runs</b>. That is the
 * whole mechanism: a duplicate arriving a millisecond later must be able to
 * <em>see</em> IN_PROGRESS and be told to wait. Claim inside the handler's
 * transaction and the duplicate's INSERT simply blocks on the unique index
 * until the first commits — which is not wrong, but it turns a fast 409 into a
 * request held open for however long the work takes, and under a retry storm
 * that is a pool of connections all waiting on each other.
 *
 * <h2>Why the read after a failed insert is its own method</h2>
 * A unique-constraint violation marks its transaction rollback-only and leaves
 * the persistence context unusable — a subsequent query on the same
 * {@code EntityManager} throws something unrelated and confusing. So the read
 * that follows a collision has to happen in a fresh transaction. Keeping the
 * insert and the read as separate {@code REQUIRES_NEW} methods on this bean is
 * what guarantees that; the orchestration above must not merge them.
 */
@Service
@RequiredArgsConstructor
public class IdempotencyStore {

    private final IdempotencyKeyRepository repository;

    /**
     * Stake the claim.
     *
     * <p><b>Throws rather than returning empty on a collision, and that is not
     * a style choice.</b> Catching the constraint violation in here does not
     * work: the violation has already marked this transaction rollback-only, so
     * returning normally makes the commit fail with
     * {@code UnexpectedRollbackException} — a confusing error nowhere near its
     * cause. The exception has to leave the transactional method so the
     * rollback happens cleanly, which means the caller catches it, outside.
     *
     * @return the new row's id
     * @throws DataIntegrityViolationException when somebody else holds this key
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long claim(Long userId, String key, String endpoint, String fingerprint) {
        // saveAndFlush, not save: the INSERT has to reach the database now so
        // the unique index can rule on it, rather than at commit where it would
        // surface too late to be turned into an answer.
        return repository.saveAndFlush(IdempotencyKey.builder()
                .userId(userId)
                .idempotencyKey(key)
                .endpoint(endpoint)
                .requestFingerprint(fingerprint)
                .state(IdempotencyState.IN_PROGRESS)
                .createdAt(LocalDateTime.now())
                .build()).getId();
    }

    /** What the winner left behind. Its own transaction — see the class note. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<IdempotencyKey> find(Long userId, String key) {
        return repository.findByUserAndKey(userId, key);
    }

    /** The work succeeded: store the answer so a duplicate can be given it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(Long id, int status, String body) {
        repository.findById(id).ifPresent(row -> {
            row.setState(IdempotencyState.COMPLETED);
            row.setResponseStatus(status);
            row.setResponseBody(body);
            row.setCompletedAt(LocalDateTime.now());
            repository.save(row);
        });
    }

    /**
     * The work did not succeed, so the claim goes away.
     *
     * <p>Deleting rather than marking it failed is the deliberate choice. A
     * client retrying after a 500 wants the operation done; handing back a
     * stored copy of the failure forever would make the key a permanent tomb
     * for an attempt that never happened. The cost is that a retry genuinely
     * re-executes — which is exactly the behaviour without any of this, so no
     * guarantee is lost.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(Long id) {
        repository.deleteById(id);
    }
}
