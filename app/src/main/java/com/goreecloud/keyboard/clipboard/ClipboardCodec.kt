package com.goreecloud.keyboard.clipboard

import java.io.*

/** Bounded versioned local representation. Not a network protocol. */
internal object ClipboardCodec {
    fun encode(collection: ClipboardCollection): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { out ->
            out.writeInt(1)
            out.writeInt(collection.items.size)
            collection.items.forEach {
                out.writeUTF(it.id)
                out.writeUTF(it.text)
                out.writeUTF(it.color.name)
                out.writeLong(it.expiresAt)
            }
        }
        return output.toByteArray()
    }

    fun decode(bytes: ByteArray): ClipboardCollection =
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == 1)
            val count = input.readInt()
            require(count in 0..ClipboardCollection.MAX_ITEMS)
            val items = List(count) {
                SavedClip(input.readUTF(), input.readUTF(), ClipColor.valueOf(input.readUTF()), input.readLong())
            }
            require(input.read() == -1)
            ClipboardCollection(items)
        }
}
