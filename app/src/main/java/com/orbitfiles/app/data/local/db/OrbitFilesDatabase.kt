package com.orbitfiles.app.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SourceFolderEntity::class,
        AutoGroupMappingEntity::class,
        CustomRuleEntity::class,
        ExecutionRunEntity::class,
        ExecutionItemEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class OrbitFilesDatabase : RoomDatabase() {
    abstract fun sourceFolderDao(): SourceFolderDao
    abstract fun autoGroupMappingDao(): AutoGroupMappingDao
    abstract fun customRuleDao(): CustomRuleDao
    abstract fun executionHistoryDao(): ExecutionHistoryDao

    companion object {
        fun build(context: Context): OrbitFilesDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                OrbitFilesDatabase::class.java,
                "orbit_files.db"
            ).build()
        }
    }
}
