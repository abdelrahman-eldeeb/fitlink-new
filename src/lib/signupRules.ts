/**
 * The server's sign-up rules (RegistrationValidator, EgyptianNationalId),
 * checked on the step that asks for them so a mistake is caught there rather
 * than on the last step. The server checks again; these only say it sooner.
 */
export const EGYPTIAN_MOBILE = /^01[0125][0-9]{8}$/
export const STRONG_PASSWORD = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{9,}$/

/** Arabic-Indic (٠–٩) and Persian (۰–۹) digits to ASCII; spaces and dashes
 *  dropped — how a number typed on an Arabic keyboard, or copied in groups,
 *  becomes the 14 digits the server stores. Mirrors EgyptianNationalId. */
export function asciiDigits(raw: string): string {
  return raw
    .replace(/[٠-٩]/g, d => String(d.charCodeAt(0) - 0x0660))
    .replace(/[۰-۹]/g, d => String(d.charCodeAt(0) - 0x06F0))
    .replace(/[\s -]/g, '')
}

export const EGYPTIAN_NATIONAL_ID = /^[0-9]{14}$/
