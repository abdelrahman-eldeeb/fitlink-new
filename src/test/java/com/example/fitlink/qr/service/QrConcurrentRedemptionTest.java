package com.example.fitlink.qr.service;

import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * One photographed code, presented twice at the same instant.
 *
 * <p>This is the QR system's worst case. A credential is money — consuming one
 * releases escrow — and the obvious defence, "check the status then write
 * USED", is a race: two scans both read ACTIVE and both settle. The design does
 * not do that. {@code QrCredential} carries an {@code @Version} column, so the
 * second writer's UPDATE matches no row and Hibernate raises
 * {@link ObjectOptimisticLockingFailureException}, which {@code consume}
 * translates into a plain {@code false}. The caller reports already-used, which
 * is exactly what it is.
 *
 * <p><b>Where the guarantee lives.</b> In the database, and this suite has
 * none — so the version check is modelled here as a compare-and-set, and what
 * these establish is that {@code consume} is correct <em>given</em> optimistic
 * locking: it treats the failure as a lost race rather than an error, and it
 * does not decide anything on its own read of the status. That the version
 * column actually behaves this way is Postgres's and Hibernate's job, and
 * nothing here checks it.
 *
 * <p>This is the same shape as the escrow release fixed in the money phase, and
 * not by coincidence — {@code claimForRelease} is the payment-side half of the
 * same problem. A scan that loses this race must also not release escrow, which
 * is why both guards exist.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrConcurrentRedemptionTest {

    private static final int THREADS = 8;
    private static final int ROUNDS = 200;
    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    @Mock private QrCredentialRepository credentialRepository;
    @Mock private TokenCipher tokenCipher;

    private QrCredentialService service;

    @BeforeEach
    void setUp() {
        QrTokenService tokenService = new QrTokenService(KEY);
        tokenService.init();
        service = new QrCredentialService(credentialRepository, tokenService, tokenCipher);
    }

    private QrCredential activeCredential() {
        QrCredential c = QrCredential.builder()
                .id(77L)
                .purpose(QrPurpose.SESSION)
                .subject(User.builder().id(31L).build())
                .build();
        c.setStatus(QrStatus.ACTIVE);
        return c;
    }

    private <T> List<T> raceOnce(Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            CyclicBarrier gate = new CyclicBarrier(THREADS);
            List<Future<T>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    gate.await(5, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            List<T> out = new java.util.ArrayList<>();
            for (Future<T> f : futures) out.add(f.get(5, TimeUnit.SECONDS));
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("concurrent redemptions of one credential: exactly one wins, every round")
    void onlyOneScanConsumes() throws Exception {
        User scanner = User.builder().id(11L).build();
        int roundsWithMultipleWinners = 0;

        for (int round = 0; round < ROUNDS; round++) {
            QrCredential credential = activeCredential();
            // Stands in for the @Version column: the first UPDATE matches the
            // row, every later one matches nothing and Hibernate raises.
            AtomicBoolean consumed = new AtomicBoolean(false);
            when(credentialRepository.saveAndFlush(any(QrCredential.class))).thenAnswer(i -> {
                if (!consumed.compareAndSet(false, true)) {
                    throw new ObjectOptimisticLockingFailureException(QrCredential.class, 77L);
                }
                return i.getArgument(0);
            });

            List<Boolean> results = raceOnce(() -> service.consume(credential, scanner));

            long winners = results.stream().filter(Boolean::booleanValue).count();
            if (winners != 1) roundsWithMultipleWinners++;
        }

        assertThat(roundsWithMultipleWinners)
                .as("""
                    %d of %d rounds had something other than exactly one winning scan. \
                    Given optimistic locking, consume() must return true to one caller \
                    and false to the rest — if this fails it is deciding on its own \
                    read of the status instead of on the version conflict.""",
                        roundsWithMultipleWinners, ROUNDS)
                .isZero();
    }

    @Test
    @DisplayName("the losing scan reports a lost race, not an error")
    void loserReturnsFalseRatherThanThrowing() {
        QrCredential credential = activeCredential();
        when(credentialRepository.saveAndFlush(any(QrCredential.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(QrCredential.class, 77L));

        assertThat(service.consume(credential, User.builder().id(11L).build()))
                .as("a lost race is an ordinary outcome the caller reports as "
                        + "already-used, not a 500")
                .isFalse();
    }

    @Test
    @DisplayName("the winning scan records who consumed it and when")
    void winnerRecordsTheScan() {
        QrCredential credential = activeCredential();
        User scanner = User.builder().id(11L).build();
        when(credentialRepository.saveAndFlush(any(QrCredential.class)))
                .thenAnswer(i -> i.getArgument(0));

        assertThat(service.consume(credential, scanner)).isTrue();
        assertThat(credential.getStatus()).isEqualTo(QrStatus.USED);
        assertThat(credential.getUsedBy()).isEqualTo(scanner);
        assertThat(credential.getUsedAt()).isNotNull();
        assertThat(credential.getUseCount())
                .as("the count is what makes a replay attempt visible in the audit trail")
                .isEqualTo(1);
    }
}
