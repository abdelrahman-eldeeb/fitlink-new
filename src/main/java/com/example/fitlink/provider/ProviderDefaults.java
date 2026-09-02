package com.example.fitlink.provider;

import com.example.fitlink.provider.email.EmailProvider;
import com.example.fitlink.provider.email.UnconfiguredEmailProvider;
import com.example.fitlink.provider.payment.MockPaymentProvider;
import com.example.fitlink.provider.payment.PaymentProvider;
import com.example.fitlink.provider.sms.SmsProvider;
import com.example.fitlink.provider.sms.UnconfiguredSmsProvider;
import com.example.fitlink.provider.storage.InMemoryStorageProvider;
import com.example.fitlink.provider.storage.StorageProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * The stand-in for every provider nobody has wired yet, and the mechanism that
 * makes wiring one a single addition.
 *
 * <h2>Why this is an @AutoConfiguration and not a plain @Configuration</h2>
 * It exists for {@code @ConditionalOnMissingBean}, and that annotation is only
 * dependable in auto-configuration. On a scanned {@code @Component} it is
 * evaluated against whatever happens to have been registered by that point in
 * the scan, which is undefined — the first attempt at this package put it on
 * the four defaults directly and the context failed to start with <em>no</em>
 * {@code PaymentProvider} bean at all, because the condition was evaluated
 * before the class it was guarding could be registered.
 *
 * <p>Auto-configurations are processed <b>after</b> every user bean, which is
 * exactly the ordering the condition needs: a real provider registered anywhere
 * in the application wins, silently and without editing this file.
 *
 * <p>Registered through {@code META-INF/spring/…AutoConfiguration.imports}. That
 * file is the whole registration — there is no component scan reaching this
 * class, so removing the entry removes the defaults.
 */
@AutoConfiguration
public class ProviderDefaults {

    @Bean
    @ConditionalOnMissingBean(EmailProvider.class)
    public EmailProvider unconfiguredEmailProvider() {
        return new UnconfiguredEmailProvider();
    }

    @Bean
    @ConditionalOnMissingBean(SmsProvider.class)
    public SmsProvider unconfiguredSmsProvider() {
        return new UnconfiguredSmsProvider();
    }

    @Bean
    @ConditionalOnMissingBean(StorageProvider.class)
    public StorageProvider inMemoryStorageProvider() {
        return new InMemoryStorageProvider();
    }

    @Bean
    @ConditionalOnMissingBean(PaymentProvider.class)
    public PaymentProvider mockPaymentProvider(
            @Value("${fitlink.qr.signing-key:}") String webhookSigningKey) {
        return new MockPaymentProvider(webhookSigningKey);
    }
}
