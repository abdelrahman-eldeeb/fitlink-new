/**
 * A server-sent-events parser fed raw text as it arrives. Chunks may split an
 * event (or a line, or a \r\n) anywhere; complete events come out through
 * `onEvent`, in order. Comment lines (": hb", the server's heartbeat) are
 * ignored, and an event with no data line is dropped, as the SSE spec says.
 */
export function createSseParser(onEvent: (name: string, data: string) => void) {
  let buffer = ''
  return (chunk: string) => {
    buffer += chunk
    let cut: number
    // An event ends at a blank line. A trailing lone \r is kept back: its \n
    // may be in the next chunk.
    while ((cut = buffer.search(/\r?\n\r?\n/)) >= 0) {
      const block = buffer.slice(0, cut)
      buffer = buffer.slice(cut).replace(/^\r?\n\r?\n/, '')
      let name = 'message'
      const data: string[] = []
      for (const line of block.split(/\r?\n/)) {
        if (line.startsWith('event:')) name = line.slice(6).trim()
        else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
      }
      if (data.length) onEvent(name, data.join('\n'))
    }
  }
}
