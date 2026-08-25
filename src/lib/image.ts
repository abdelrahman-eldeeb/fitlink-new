/**
 * Client-side downscale before upload.
 *
 * Images here are stored inline as base64 in a TEXT column, and base64 inflates
 * bytes by ~33% on top of whatever the camera produced. A modern phone photo is
 * 3-6MB, which becomes an 8MB request body and an 8MB row that every venue card
 * then has to download. Resizing in the browser keeps a cover around 150-250KB.
 */

const MAX_EDGE = 1400
const QUALITY = 0.82

/** Formats a browser will actually render once the bytes come back out of the
 *  TEXT column. HEIC is here because iPhones produce it and Safari renders it,
 *  even though most desktop canvases can't decode it for the downscale. */
const IMAGE_EXTENSIONS = /\.(jpe?g|png|gif|webp|avif|bmp|heic|heif)$/i

/**
 * Whether this file is a picture.
 *
 * `accept="image/*"` on the input is only a filter in the picker — every OS
 * dialog lets the user switch to "All Files" and choose a PDF anyway. That
 * matters more here than it looks: fileToScaledDataUrl deliberately falls back
 * to the untouched bytes when a canvas can't decode the file, so an unchecked
 * PDF doesn't fail loudly, it gets base64'd and stored as the cover, and every
 * venue card renders a broken image from then on.
 *
 * MIME type is the primary check; the extension is the fallback for the cases
 * where the OS hands over an empty `type` (common for HEIC).
 */
export function isImageFile(file: File): boolean {
  if (file.type) return file.type.startsWith('image/')
  return IMAGE_EXTENSIONS.test(file.name)
}

export async function fileToScaledDataUrl(
  file: File,
  maxEdge = MAX_EDGE,
  quality = QUALITY,
): Promise<string> {
  const original = await readAsDataUrl(file)

  // A canvas can't decode every format (HEIC on some browsers, SVG); if the
  // decode fails, fall back to the untouched file rather than losing the upload.
  let bitmap: HTMLImageElement
  try {
    bitmap = await loadImage(original)
  } catch {
    return original
  }

  const scale = Math.min(1, maxEdge / Math.max(bitmap.width, bitmap.height))
  if (scale === 1 && original.length < 400_000) return original

  const canvas = document.createElement('canvas')
  canvas.width = Math.round(bitmap.width * scale)
  canvas.height = Math.round(bitmap.height * scale)
  const ctx = canvas.getContext('2d')
  if (!ctx) return original
  ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height)

  // JPEG rather than PNG: covers are photographs, and PNG would undo the saving.
  return canvas.toDataURL('image/jpeg', quality)
}

function readAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(reader.result as string)
    reader.onerror = reject
    reader.readAsDataURL(file)
  })
}

function loadImage(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image()
    img.onload = () => resolve(img)
    img.onerror = reject
    img.src = src
  })
}

/** Natural pixel dimensions of a file, read before any downscaling. */
export async function readImageSize(file: File): Promise<{ width: number; height: number }> {
  const dataUrl = await readAsDataUrl(file)
  const img = await loadImage(dataUrl)
  return { width: img.naturalWidth, height: img.naturalHeight }
}
