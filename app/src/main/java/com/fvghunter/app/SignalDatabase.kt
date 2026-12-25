package com.fvghunter.app
import android.content.Context
import androidx.room.*
@Entity(tableName="signals") data class SignalEntity(@PrimaryKey(autoGenerate=true) val id:Long=0,val symbol:String,val direction:String,val kind:String,val entry:Double,val stop:Double,val target:Double,val reason:String,val time:Long)
@Dao interface SignalDao { @Query("SELECT * FROM signals ORDER BY time DESC") suspend fun all():List<SignalEntity>; @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun add(s:SignalEntity); @Query("DELETE FROM signals WHERE id=:id") suspend fun delete(id:Long) }
@Database(entities=[SignalEntity::class],version=1,exportSchema=false) abstract class SignalDatabase:RoomDatabase(){ abstract fun signals():SignalDao; companion object { @Volatile private var instance:SignalDatabase?=null; fun get(c:Context)=instance?: synchronized(this){instance?:Room.databaseBuilder(c.applicationContext,SignalDatabase::class.java,"fvg_hunter.db").build().also{instance=it}} } }
