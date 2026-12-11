package bruhcollective.itaysonlab.jetispot.core.util

import retrofit2.Retrofit

inline fun <reified T : Any> Retrofit.create(baseUrl: String): T =
    newBuilder().baseUrl(baseUrl).build().create(T::class.java)