package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.vector.VectorTileSnapshot
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class VectorTileSnapshotTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun exactSnapshotRejectsStaleReceiptCorruptionAndForeignCollision() {
        val stamp=VectorTileSnapshot.Stamp(UUID.randomUUID(),7,UUID.randomUUID(),ByteArray(32){1})
        val a=VectorTileSnapshot.Entry(VectorTileSnapshot.Key("ink",1,0,512,512),
            IntArray(256*256) { if(it%17==0) 0x80402010.toInt() else 0 })
        val b=VectorTileSnapshot.Entry(VectorTileSnapshot.Key("ink",0,1,512,512),
            IntArray(256*256) { if(it%3==0) -1 else 0x00000003 })
        val path=File(folder.root,"snapshot.vtc")
        VectorTileSnapshot.save(path,stamp,listOf(a,b))
        val entries=VectorTileSnapshot.load(path,stamp){true}
        assertEquals(listOf(a.key,b.key),entries.map { it.key })
        assertArrayEquals(a.pixels,entries[0].pixels);assertArrayEquals(b.pixels,entries[1].pixels)
        assertThrows(IllegalArgumentException::class.java) {
            VectorTileSnapshot.load(path,stamp.copy(sequence=8)){true}
        }
        assertThrows(IllegalArgumentException::class.java) {
            VectorTileSnapshot.load(path,stamp.copy(renderer=ByteArray(32))){true}
        }
        val good=path.readBytes()
        path.writeBytes(good.copyOf().apply{this[200]=(this[200].toInt() xor 1).toByte()})
        assertThrows(IllegalArgumentException::class.java){VectorTileSnapshot.load(path,stamp){true}}
        // Recognized owner, stale/corrupt derived cache can be refreshed, not source authority.
        VectorTileSnapshot.save(path,stamp.copy(sequence=8),listOf(b))
        assertArrayEquals(b.pixels,VectorTileSnapshot.load(path,stamp.copy(sequence=8)){true}.single().pixels)
        val before=path.readBytes()
        assertThrows(IllegalArgumentException::class.java){VectorTileSnapshot.save(path,stamp.copy(identity=UUID.randomUUID()),listOf(a))}
        assertArrayEquals(before,path.readBytes())
        val foreign=File(folder.root,"foreign.vtc");foreign.writeBytes(byteArrayOf(1,2,3))
        assertThrows(IllegalArgumentException::class.java){VectorTileSnapshot.save(foreign,stamp,listOf(a))}
        assertArrayEquals(byteArrayOf(1,2,3),foreign.readBytes())
        assertThrows(java.util.concurrent.CancellationException::class.java){VectorTileSnapshot.load(path,stamp.copy(sequence=8)){false}}
    }

    @Test fun lazyIndexChecksOnlyRequestedPayloadAndCorruptTileCannotPoisonOtherTile() {
        val stamp=VectorTileSnapshot.Stamp(UUID.randomUUID(),1,UUID.randomUUID(),ByteArray(32){7})
        val a=VectorTileSnapshot.Entry(VectorTileSnapshot.Key("v",0,0,512,512),IntArray(256*256){-1})
        val b=VectorTileSnapshot.Entry(VectorTileSnapshot.Key("v",1,0,512,512),IntArray(256*256){0xff334455.toInt()})
        val file=File(folder.root,"lazy.vtc")
        VectorTileSnapshot.save(file,stamp,listOf(a,b))
        java.io.RandomAccessFile(file,"rw").use { r->
            r.seek(r.length()-100);val v=r.readByte();r.seek(r.length()-100);r.writeByte(v.toInt() xor 1)
        }
        val index=VectorTileSnapshot.readIndex(file,stamp)
        assertArrayEquals(a.pixels,index.read(a.key){true}!!.pixels)
        assertThrows(IllegalArgumentException::class.java){index.read(b.key){true}}
        assertArrayEquals(a.pixels,index.read(a.key){true}!!.pixels)
    }
}
