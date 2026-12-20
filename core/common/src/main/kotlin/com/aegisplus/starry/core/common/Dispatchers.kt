package com.aegisplus.starry.core.common

import javax.inject.Qualifier

/** Coroutine dispatchers, injected so tests can replace them. */
enum class StarryDispatcher { Default, IO }

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class Dispatcher(val dispatcher: StarryDispatcher)

/** Application-wide scope that outlives screens (e.g. for background generation). */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
