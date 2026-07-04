package com.ianmusica.android.di

import javax.inject.Qualifier

/**
 * Marks a CoroutineScope bound to the application lifecycle.
 * Used for background work in @Singleton-scoped classes that don't have
 * a natural lifecycle owner (e.g. MusicRepository).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.FUNCTION, AnnotationTarget.TYPE)
annotation class ApplicationScope
