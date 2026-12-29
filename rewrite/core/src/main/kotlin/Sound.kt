package app.musicode.core

import kotlin.math.*

val centers=listOf(31,62,125,250,500,1000,2000,4000,8000,16000)
data class Peak(val hz:Int,val db:Int=0,val q10:Int=14)
data class Sound(
    val enabled:Boolean=true,
    val parametric:Boolean=false,
    val bands:List<Int> = List(10){0},
    val peaks:List<Peak> = listOf(80,300,1000,3500,10000).map{Peak(it)},
    val pre:Int=0,val balance:Int=0,val bass:Int=0
){
    val flat get() = !enabled || (pre==0 && balance==0 && bass==0 &&
        if(parametric)peaks.all{it.db==0} else bands.all{it==0})
    fun encode()=(listOf(if(enabled)1 else 0,if(parametric)1 else 0,pre,balance,bass)+bands+
        peaks.flatMap{listOf(it.hz,it.db,it.q10)}).joinToString(",")
    companion object{
        fun decode(raw:String?):Sound=runCatching{
            val n=raw!!.split(',').map{it.toInt()}
            require(n.size==30)
            Sound(n[0]==1,n[1]==1,n.subList(5,15).map{it.coerceIn(-12,12)},
                n.drop(15).chunked(3).map{Peak(it[0].coerceIn(20,20000),it[1].coerceIn(-12,12),it[2].coerceIn(3,100))},
                n[2].coerceIn(-18,12),n[3].coerceIn(-100,100),n[4].coerceIn(0,12))
        }.getOrDefault(Sound())
    }
}

// Transposed direct form II, independent history per channel.
private class Filter(val b0:Double,val b1:Double,val b2:Double,val a1:Double,val a2:Double,channels:Int){
    private val z1=DoubleArray(channels)
    private val z2=DoubleArray(channels)
    fun step(x:Double,ch:Int):Double{
        val y=b0*x+z1[ch]
        z1[ch]=b1*x-a1*y+z2[ch]
        z2[ch]=b2*x-a2*y
        return y
    }
    fun response(w:Double):Double{
        fun power(x:Double,y:Double,z:Double):Double{
            val re=x+y*cos(w)+z*cos(2*w)
            val im=y*sin(w)+z*sin(2*w)
            return re*re+im*im
        }
        return 10*log10(power(b0,b1,b2)/power(1.0,a1,a2))
    }
}

class Signal(private val s:Sound,private val rate:Int,channels:Int){
    private val filters=mutableListOf<Filter>()
    private val gain=DoubleArray(channels){ch->
        val pan=when{
            channels!=2->1.0
            ch==0->1-max(0,s.balance)/100.0
            else->1+min(0,s.balance)/100.0
        }
        if(!s.enabled)1.0 else 10.0.pow(s.pre/20.0)*pan
    }
    init{
        if(s.enabled){
            val eq=if(s.parametric)s.peaks else centers.mapIndexed{i,f->Peak(f,s.bands[i])}
            for(p in eq){
                if(p.db==0||p.hz>=rate*.49)continue
                val w=2*PI*p.hz/rate
                val a=10.0.pow(p.db/40.0)
                val k=sin(w)/(p.q10*.2)
                val d=1+k/a
                val c=-2*cos(w)/d
                filters+=Filter((1+k*a)/d,c,(1-k*a)/d,c,(1-k/a)/d,channels)
            }
            if(s.bass>0){
                val w=2*PI*120/rate
                val a=10.0.pow(s.bass/40.0)
                val c=cos(w)
                val k=sqrt(2*a)*sin(w)
                val u=a+1
                val v=a-1
                val d=u+v*c+k
                filters+=Filter(a*(u-v*c+k)/d,2*a*(v-u*c)/d,a*(u-v*c-k)/d,
                    -2*(v+u*c)/d,(u+v*c-k)/d,channels)
            }
        }
    }
    fun response(hz:Double)=if(s.enabled)s.pre+filters.sumOf{it.response(2*PI*hz/rate)} else 0.0
    fun sample(x:Double,ch:Int):Double{
        var y=x*gain[ch]
        for(i in filters.indices)y=filters[i].step(y,ch)
        return y
    }
}
