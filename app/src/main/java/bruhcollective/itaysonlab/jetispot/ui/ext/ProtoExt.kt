package bruhcollective.itaysonlab.jetispot.ui.ext

import com.google.protobuf.Any
import com.google.protobuf.ByteString
import com.google.protobuf.MessageLite
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

private val protoParseMethodCache = ConcurrentHashMap<String, Method>()

fun Any.dynamicUnpack(): MessageLite {
  val method = protoParseMethodCache.computeIfAbsent(typeUrl) { url ->
    val className = url.substringAfter("/").let {
      if (!it.startsWith("com.spotify")) "com.spotify.$it" else it
    }
    Class.forName(className).getMethod("parseFrom", ByteString::class.java)
  }
  return method.invoke(null, value) as MessageLite
}
