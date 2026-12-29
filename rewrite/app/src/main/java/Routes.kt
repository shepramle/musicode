package app.musicode.player

import android.content.Context
import android.media.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

class Routes(context:Context){
    private val manager=context.getSystemService(AudioManager::class.java)
    private val prefs=context.getSharedPreferences("musicode",0)
    private val handler=Handler(Looper.getMainLooper())
    private var checked=0L
    private val refresh=Runnable{update(true)}
    private val changes=object:AudioDeviceCallback(){
        override fun onAudioDevicesAdded(addedDevices:Array<out AudioDeviceInfo>){later()}
        override fun onAudioDevicesRemoved(removedDevices:Array<out AudioDeviceInfo>){later()}
    }
    private fun later(){handler.removeCallbacks(refresh);handler.postDelayed(refresh,500)}
    fun start(){update(true);manager.registerAudioDeviceCallback(changes,handler)}
    fun stop(){manager.unregisterAudioDeviceCallback(changes);handler.removeCallbacks(refresh)}
    fun update(force:Boolean=false){
        if(!force && SystemClock.elapsedRealtime()-checked<5000)return
        checked=SystemClock.elapsedRealtime()
        val route=runCatching{
            if(Build.VERSION.SDK_INT>=33)manager.getAudioDevicesForAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            ).firstOrNull() else null
        }.getOrNull()
        val device=route?:runCatching{
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull{
                it.type in listOf(3,4,8,11,12,22,26,27)
            }
        }.getOrNull()
        val type=when(device?.type){
            3,4->"wired"
            8,26,27,30->"bt"
            11,12,22->"usb"
            2,24,null->"speaker"
            else->"other"
        }
        val name=if(type in setOf("bt","usb","other"))device?.productName?.toString().orEmpty() else ""
        val id=if(name.isEmpty())type else "$type:$name"
        if(id!=prefs.getString("output",null)||prefs.getBoolean("estimated",false)!=(route==null))
            prefs.edit().putString("output",id).putBoolean("estimated",route==null).apply()
    }
}
