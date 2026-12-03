package ru.monica.wear.ui

import java.io.InputStream
import java.io.ByteArrayOutputStream

fun readBounded(stream: InputStream, limit: Int): ByteArray {
    val out=ByteArrayOutputStream(); val buffer=ByteArray(8192)
    while(true) { val count=stream.read(buffer); if(count<0) break; require(out.size()+count<=limit) { "input_too_large" }; out.write(buffer,0,count) }
    return out.toByteArray()
}
