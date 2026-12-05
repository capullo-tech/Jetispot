package bruhcollective.itaysonlab.jetispot.ui.ext

import com.google.protobuf.Any
import com.google.protobuf.ByteString
import com.google.protobuf.MessageLite

fun Any.dynamicUnpack(): MessageLite {
  val className = typeUrl.split("/")[1].let {
    if (!it.startsWith("com.spotify")) "com.spotify.${it}" else it
  }
  val clazz = Class.forName(className)
  return clazz.getMethod("parseFrom", ByteString::class.java).invoke(null, value) as MessageLite
}