package com.goreecloud.keyboard.clipboard

import java.io.*

/** Bounded versioned local representation. Not a network protocol. */
internal object ClipboardCodec {
    fun encode(collection: ClipboardCollection): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { out ->
            out.writeInt(2)
            out.writeInt(collection.items.size)
            collection.items.forEach {
                out.writeUTF(it.id)
                out.writeUTF(it.text)
                out.writeUTF(it.color.name)
                out.writeLong(it.expiresAt)
                out.writeUTF(it.title)
                out.writeLong(it.createdAt)
                out.writeBoolean(it.pinned)
            }
        }
        return output.toByteArray()
    }

    fun decode(bytes: ByteArray): ClipboardCollection =
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val schema = input.readInt()
            require(schema in 1..2)
            val count = input.readInt()
            require(count in 0..ClipboardCollection.MAX_ITEMS)
            val items = List(count) {
                val id = input.readUTF()
                val text = input.readUTF()
                val color = ClipColor.valueOf(input.readUTF())
                val expiresAt = input.readLong()
                if (schema == 1) SavedClip(id, text, color, expiresAt,
                    createdAt = (expiresAt - ClipboardCollection.FIRST_TTL_MS).coerceAtLeast(1))
                else SavedClip(id, text, color, expiresAt, input.readUTF(), input.readLong(), input.readBoolean())
            }
            require(input.read() == -1)
            ClipboardCollection(items)
        }
}
