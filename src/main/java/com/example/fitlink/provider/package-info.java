/**
 * The seams between this application and the outside services it will one day
 * use: payments, object storage, email, SMS.
 *
 * <h2>What these are for</h2>
 * None of them is implemented against a real vendor, and that is the point of
 * the phase that created them. The requirement was never "integrate Paymob" —
 * it was that integrating Paymob later must not mean rewriting booking, class,
 * package, membership, penalty, escrow or ledger logic. So the interface goes
 * in first, with a mock behind it, and the domain is written against the
 * interface while there is still nothing to be tempted by.
 *
 * <h2>The rule</h2>
 * <b>No class outside this package may import a vendor SDK.</b> If a Paymob
 * type, an S3 client or a mail library ever appears in
 * {@code payment.service}, {@code booking.service} or a controller, the seam
 * has failed and the next provider change is a rewrite again.
 *
 * <h2>The shape every one of them follows</h2>
 * {@code isConfigured()}, borrowed from {@code fitness.provider} where it
 * already earns its keep: a deployment without credentials says so, out loud,
 * instead of failing halfway through a redirect or silently dropping a
 * message. Callers ask before they act, and the mock answers honestly about
 * being a mock.
 */
package com.example.fitlink.provider;
