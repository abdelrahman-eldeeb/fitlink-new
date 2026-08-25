package com.example.fitlink.user.repository;

import com.example.fitlink.user.model.OAuthAccount;
import com.example.fitlink.user.model.OAuthProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OAuthAccountRepository extends JpaRepository<OAuthAccount, Long> {

    /**
     * Step 2 of the sign-in flow: the verified provider id resolves
     * straight to a linked account. Backed by the unique index
     * uq_oauth_accounts_provider_user.
     */
    Optional<OAuthAccount> findByProviderAndProviderUserId(OAuthProvider provider,
                                                           String providerUserId);

    /** "Is Google already linked?" — drives the account-settings screen. */
    Optional<OAuthAccount> findByUserIdAndProvider(Long userId, OAuthProvider provider);

    /** Everything linked to one account, for the settings list. */
    List<OAuthAccount> findByUserId(Long userId);

    /**
     * Guards the "you may not unlink your only way in" rule: an account
     * with no password and exactly one linked identity would become
     * unreachable if that identity were removed.
     */
    long countByUserId(Long userId);
}
