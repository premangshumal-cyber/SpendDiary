import { registerPlugin } from '@capacitor/core'

interface Documents {
  create(options: { name: string }): Promise<{ cancelled: boolean }>
  write(options: { data: string }): Promise<void>
  finish(): Promise<void>
}
const documents = registerPlugin<Documents>('DiaryDocuments')

function encode(chunk: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result).split(',')[1])
    reader.onerror = () => reject(reader.error)
    reader.readAsDataURL(chunk)
  })
}

export async function saveDocument(name: string, file: Blob) {
  const { cancelled } = await documents.create({ name })
  if (cancelled) return false
  const size = 192 * 1024
  try {
    for (let i = 0; i < file.size; i += size) {
      await documents.write({ data: await encode(file.slice(i, i + size)) })
    }
  } finally {
    await documents.finish()
  }
  return true
}
