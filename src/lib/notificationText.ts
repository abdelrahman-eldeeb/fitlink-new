import type { TFunction } from 'i18next'
import type { NotificationResponse } from '../api/notifications'

/**
 * The title and body to show for a notification, in the user's language.
 *
 * <p>Three layers, in order. A row with a `messageKey` renders from the
 * translation files with its stored params interpolated. A row without one —
 * anything written before notifications became translatable, since there is no
 * way to recover a key from prose — falls back to the English the server
 * stored. And if a key is present but missing from the translation files, the
 * stored English wins over showing the user a raw key.
 *
 * <p>That last case is why `t` is called with an explicit `defaultValue`
 * instead of letting i18next echo the key back: an untranslated notification
 * should read as a slightly-wrong-language sentence, never as
 * "notif.booking.created.body".
 */
export function notificationText(n: NotificationResponse, t: TFunction) {
  if (!n.messageKey) return { title: n.title, body: n.body }

  const params = n.params ?? {}
  return {
    title: t(`notif.${n.messageKey}.title`, { ...params, defaultValue: n.title }),
    body: t(`notif.${n.messageKey}.body`, { ...params, defaultValue: n.body }),
  }
}
