/**
 * The text inside a FitLink redemption QR: `FITLINK:REDEEM:v1:<token>`.
 *
 * It is deliberately not a link, so a phone's own camera app has nothing to
 * open — the only way to redeem a code is this app's scanner, signed in as the
 * coach or gym. The prefix is not a secret and is not what keeps a copied code
 * from working; the server is (see QrPayload.java).
 *
 * The scanner uses this only to tell a FitLink code from a Wi-Fi or menu QR
 * without a round trip. It never takes the token out: the whole payload goes to
 * the server, which parses it itself.
 */
export const QR_REDEEM_PREFIX = 'FITLINK:REDEEM:v1:'

export function isRedemptionPayload(text: string): boolean {
  const trimmed = text.trim()
  return trimmed.startsWith(QR_REDEEM_PREFIX) && trimmed.length > QR_REDEEM_PREFIX.length
}
