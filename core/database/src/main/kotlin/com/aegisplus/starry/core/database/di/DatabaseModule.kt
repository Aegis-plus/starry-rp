package com.aegisplus.starry.core.database.di

import android.content.Context
import androidx.room.Room
import com.aegisplus.starry.core.database.StarryDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): StarryDatabase =
        Room.databaseBuilder(context, StarryDatabase::class.java, "starry.db").build()

    @Provides fun characterDao(db: StarryDatabase) = db.characterDao()
    @Provides fun personaDao(db: StarryDatabase) = db.personaDao()
    @Provides fun chatDao(db: StarryDatabase) = db.chatDao()
}
