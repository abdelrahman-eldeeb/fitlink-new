/**
 * Demo content in both app languages.
 *
 * The showcase's screen labels live in translation.json like the rest of the
 * app. The demo content itself (names, reasons, explanations the rules write)
 * is data: it carries both languages side by side here, the way a real
 * service would later answer in the user's language. Arabic is Claude's.
 */
export type Lang = 'en' | 'ar'

export interface Text { en: string; ar: string }

export const tx = (en: string, ar: string): Text => ({ en, ar })

/** Same text in both languages (names, codes, numbers). */
export const same = (s: string): Text => ({ en: s, ar: s })

export function joinText(parts: Text[], sepEn = ', ', sepAr = '، '): Text {
  return { en: parts.map(p => p.en).join(sepEn), ar: parts.map(p => p.ar).join(sepAr) }
}

/** Arabic-Indic and Persian digits to Latin, so typed numbers parse in both languages. */
export function latinDigits(s: string): string {
  return s.replace(/[٠-٩]/g, d => String(d.charCodeAt(0) - 0x0660)).replace(/[۰-۹]/g, d => String(d.charCodeAt(0) - 0x06f0))
}
