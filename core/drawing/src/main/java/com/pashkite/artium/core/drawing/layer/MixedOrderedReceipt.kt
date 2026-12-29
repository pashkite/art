package com.pashkite.artium.core.drawing.layer

import java.util.UUID

/** Single-store atomic ordering experiment. One private owner; not a
 * cross-store transaction or protection from hostile direct writers.
 * Raster starts with exactly one unlinked layer-bootstrap receipt;
 * vector starts at zero. The next global ordinal is the sum of current
 * local sequences. Each target records the exact observed other receipt
 * alongside its own durable mutation, in the same transaction. */
internal object MixedOrdering {
    enum class Store(val baseline:Long) { RASTER(1), VECTOR(0) }
    data class Receipt(val sequence:Long,val nonce:UUID) { init { require(sequence>=0) } }
    data class Link(val ordinal:Long,val other:Receipt) { init { require(ordinal>0) } }
    data class Stamp(val local:Receipt,val link:Link?)
    private fun counterpart(store:Store)=if(store==Store.RASTER) Store.VECTOR else Store.RASTER
    fun localValid(store:Store,stamp:Stamp) {
        require(stamp.local.sequence>=store.baseline)
        val link=stamp.link
        require((link==null)==(stamp.local.sequence==store.baseline)) { "Missing or unexpected ordered link" }
        if(link!=null) {
            require(link.other.sequence>=counterpart(store).baseline)
            require(link.ordinal==Math.subtractExact(Math.addExact(stamp.local.sequence,link.other.sequence),1L))
        }
    }
    fun next(store:Store,local:Stamp,other:Receipt):Link {
        localValid(store,local)
        require(other.sequence>=counterpart(store).baseline)
        val previous=local.link
        if(previous!=null) {
            require(other.sequence>=previous.other.sequence) { "Counterpart receipt regressed" }
            if(other.sequence==previous.other.sequence) require(other==previous.other) { "Counterpart receipt diverged" }
        }
        val ordinal=Math.addExact(local.local.sequence,other.sequence)
        require(ordinal>(previous?.ordinal ?:0L))
        require(local.local.sequence<Long.MAX_VALUE)
        return Link(ordinal,other)
    }

    /** Given both stores after independently durable replay, exactly one
     * latest action must link to the current receipt of the other store.
     * The non-latest observed receipt may be older but cannot be ahead or
     * have a different nonce at the same sequence. */
    fun validatePair(raster:Stamp,vector:Stamp):Long {
        localValid(Store.RASTER,raster);localValid(Store.VECTOR,vector)
        fun compatible(link:Link?,other:Receipt) {
            if(link!=null) {
                require(link.other.sequence<=other.sequence) { "Ordered counterpart is ahead" }
                if(link.other.sequence==other.sequence) require(link.other==other) { "Ordered counterpart nonce mismatch" }
            }
        }
        compatible(raster.link,vector.local);compatible(vector.link,raster.local)
        val total=Math.subtractExact(Math.addExact(raster.local.sequence,vector.local.sequence),1L)
        if(total==0L) return total
        val r=raster.link?.ordinal ?:0;val v=vector.link?.ordinal ?:0
        require(r!=v && maxOf(r,v)==total) { "Ordered pair global ordinal gap or duplicate" }
        if(r>v) require(raster.link!!.other==vector.local) { "Latest raster link mismatch" }
        else require(vector.link!!.other==raster.local) { "Latest vector link mismatch" }
        return total
    }
}
