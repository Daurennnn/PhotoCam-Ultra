package com.photocamultra
import java.util.concurrent.*
import kotlin.math.*
const val W=2048; const val H=1536
val R=java.util.Random(5)
fun pr(e:Double,iso:Int,ori:Int=1)=DngWriter.Params(W,H,doubleArrayOf(64.0,64.0,64.0,64.0),1023L,intArrayOf(0,1,1,2),null,null,null,null,null,null,21,null,listOf(1.0,1.0,1.0),ori,null,1f,24f,"x","y",e,1.7,iso,6.0,null,noiseProfile=nz(iso))
fun nz(iso:Int)=doubleArrayOf(2e-6*iso, 1.2e-6+3e-10*iso*iso)
/** lin 0.. → noisy raw */
fun raw(iso:Int,f:(Int,Int)->Double):ShortArray{ val o=ShortArray(W*H); val (s,oo)=nz(iso); for(y in 0 until H) for(x in 0 until W){ val v=f(x,y); val n=v+R.nextGaussian()*sqrt(s*max(0.0,v)+oo); o[y*W+x]=(64+n*959).roundToInt().coerceIn(0,1023).toShort() }; return o }
fun hash(a:Int,b:Int):Double{ var h=a*374761393+b*668265263; h=(h xor (h ushr 13))*1274126177; return ((h xor (h ushr 16)) and 0xffff)/65535.0 }
fun noise(x:Double,y:Double):Double{ val x0=floor(x); val y0=floor(y); val u=x-x0; val v=y-y0; val a=x0.toInt(); val b=y0.toInt(); val s=u*u*(3-2*u); val t=v*v*(3-2*v)
 return (hash(a,b)*(1-s)+hash(a+1,b)*s)*(1-t)+(hash(a,b+1)*(1-s)+hash(a+1,b+1)*s)*t }
fun scene(x:Double,y:Double)=0.02+0.5*(0.5*noise(x/60,y/60)+0.3*noise(x/9+7,y/9)+0.2*noise(x/3.1,y/3.1+9)).pow(2)
/** Results outside their limits. The limits sit a little above what version 0.73 reaches, so they show when a change makes something worse; the program ends with an error if there are any. */
val failed=ArrayList<String>()
fun expect(name:String,v:Double,range:ClosedFloatingPointRange<Double>){ if(v !in range){ failed.add("$name: ${"%.5f".format(v)}, expected ${range.start} to ${range.endInclusive}"); println("  FAILED ${failed.last()}") } }
class Res(val p:DngWriter.Params,val img:Array<FloatArray>)
fun run(ms:MergeSession,frames:List<Triple<ShortArray,DngWriter.Params,Long>>,name:String?=null,pack:Boolean=true):Res{ val l=CountDownLatch(1); var r:Res?=null; val t=System.nanoTime(); var t1=0L
 ms.onError={it.printStackTrace();l.countDown()}
 ms.onFinished={p,rd,_,pv->t1=System.nanoTime(); val a=Array(p.h){FloatArray(p.w)}; Par.rows(p.h){s,e->val w=ShortArray(p.w); for(y in s until e){rd(y,w); for(x in 0 until p.w)a[y][x]=(((w[x].toInt() and 0xffff)-p.black[0])/(p.white-p.black[0])).toFloat()}}; r=Res(p,a)
  if(name!=null){ val f=DngWriter.encode(p,pack,rd); java.io.File("build/tests/$name.dng").writeBytes(f.bytes()); java.io.File("build/tests/${name}_u.dng").writeBytes(DngWriter.encode(p,false,rd).bytes());
   val bi=java.awt.image.BufferedImage(pv!![0],pv[1],1); bi.setRGB(0,0,pv[0],pv[1],pv,2,pv[0]); javax.imageio.ImageIO.write(bi,"png",java.io.File("build/tests/$name.png")) }
  l.countDown()}
 for((d,p,e) in frames) ms.addFrame(d,W,H,p,null,e); l.await(); println("  ${ms.mode} ${frames.size} frames: ${(t1-t)/1000000} ms total, last frame ${ms.frameMs} ms"); return r!! }
fun rms(r:Res,x0:Int,y0:Int,x1:Int,y1:Int,k:Double,t:(Int,Int)->Double):Double{ var s=0.0;var n=0; for(y in y0 until y1)for(x in x0 until x1){val d=r.img[y][x]*k-t(x,y); s+=d*d;n++}; return sqrt(s/n)}
fun mean(r:Res,x0:Int,y0:Int,x1:Int,y1:Int):Double{ var s=0.0;var n=0; for(y in y0 until y1)for(x in x0 until x1){s+=r.img[y][x];n++}; return s/n}

fun trails(){ println("TRAILS")
 val n=20; val bg={x:Int,y:Int->if(y<500) 0.004 else 0.02+0.02*noise(x/40.0,y/40.0)}
 // light moving right 90 px a frame at row 900; width 10; brightness 0.3 per full crossing; 2nd light joins at frame edges exactly
 fun frame(k:Int):ShortArray{ val v=DoubleArray(W); for(x in 0 until W){ // time light centre at x: t=(x-60)/90 frames ; exposure share of the 10px wide light inside the frame
    val t0=(x-65-60)/90.0; val t1=(x-55-60)/90.0; val s=(min(t1,k+1.0)-max(t0,k.toDouble())).coerceAtLeast(0.0)/(t1-t0); v[x]=0.5*s }
   return raw(100){x,y->bg(x,y)+(if(y in 895..905) v[x] else 0.0)+(if(x in 300..306&&y in 200..206) 0.8 else 0.0)} }
 val r=run(MergeSession(MergeMode.TRAILS,n,false,0,Blend.LIGHTEN,0.0),List(n){Triple(frame(it),pr(1.0,100),1000000000L)},"trails")
 val line=(140..1700).map{x->(896..904).map{r.img[it][x]}.average()}; println("  line brightness min ${"%.3f".format(line.min())} max ${"%.3f".format(line.max())} (want ~0.52 everywhere)")
 expect("trails: darkest part of the line",line.min(),0.45..0.60); expect("trails: brightest part",line.max(),0.45..0.62); expect("trails: dark sky",mean(r,800,50,1800,400),0.0036..0.0046)
 println("  low spots at ${line.indices.filter{line[it]<0.45}.map{it+140}.take(40)}"); println("  dark sky noise ${"%.5f".format(rms(r,800,50,1800,400,1.0){x,y->0.004})} single ${"%.5f".format(sqrt(nz(100)[0]*0.004+nz(100)[1]))}  mean ${"%.4f".format(mean(r,800,50,1800,400))} want 0.004")
 // plain lighten for comparison
 val r2=run(MergeSession(MergeMode.MULTI,n,false,0,Blend.LIGHTEN,0.0),List(n){Triple(frame(it),pr(1.0,100),1000000000L)}); val l2=(140..1700).map{x->(896..904).map{r2.img[it][x]}.average()}; println("  old way: min ${"%.3f".format(l2.min())} max ${"%.3f".format(l2.max())}, sky mean ${"%.4f".format(mean(r2,800,50,1800,400))}")
}
fun hdr(){ println("HDR"); val exps=listOf(0.01 to 100,0.04 to 100,0.0025 to 100,0.04 to 400,0.04 to 400)
 val truth={x:Double,y:Double->scene(x,y)*(if(x>1400) 5.0 else if (y>1100) 0.04 else 1.0)}   // 1.0 = clip at reference
 val fr=exps.mapIndexed{k,(e,i)-> val a=k*0.0025; val sx=k*7.0; val sy=-k*5.0; val c=cos(a); val s=sin(a); val g=e*i/(0.01*100)
  Triple(raw(i){x,y-> // frame pixel (x,y) sees ref position
     val u=x-W/2.0-sx; val v=y-H/2.0-sy; val rx=c*u+s*v+W/2; val ry=-s*u+c*v+H/2
     val mov= if(k>0&&hypot(x-600.0-k*60,y-600.0)<40) 0.6 else 0.0; min(1.0,(truth(rx,ry)+mov)*g)},pr(e,i),(e*1e9).toLong()) }
 for(fine in listOf(false,true)){ val ms=MergeSession(MergeMode.HDR,5,true,1,Blend.AVERAGE,0.0,MergeOpts(fine=fine)); val r=run(ms,fr.map{Triple(it.first.copyOf(),it.second,it.third)},if(fine)"hdr" else null); val k=2.0.pow(r.p.baselineExposure)
  expect("HDR middle tones",rms(r,200,200,1300,1000,k){x,y->truth(x+.0,y+.0)},0.0..0.012); expect("HDR bright part",rms(r,1500,200,1900,1000,k){x,y->truth(x+.0,y+.0)},0.0..(if(fine)0.06 else 0.11))
  println("  fine=$fine lift ${"%.2f".format(r.p.baselineExposure)}  mid err ${"%.4f".format(rms(r,200,200,1300,1000,k){x,y->truth(x+.0,y+.0)})}  shadows err ${"%.5f".format(rms(r,200,1200,1300,1450,k){x,y->truth(x+.0,y+.0)})} single ${"%.5f".format(sqrt(nz(100)[0]*0.004+nz(100)[1]))} bright err ${"%.4f".format(rms(r,1500,200,1900,1000,k){x,y->truth(x+.0,y+.0)})}  mover ${"%.4f".format(rms(r,560,560,900,640,k){x,y->truth(x+.0,y+.0)})}") } }
fun night(){ println("NIGHT"); val n=16; val stars=List(500){Triple(R.nextDouble()*W,R.nextDouble()*H*1.0,0.06+0.5*R.nextDouble().pow(4))}
 fun fr(k:Int,ori:Int):ShortArray{ val a=k*0.0012; val img=Array(H){FloatArray(W)}; val cx=300.0; val cy=2600.0
  for((sx,sy,b) in stars){ val u=sx-cx; val v=sy-cy; val x=cos(a)*u-sin(a)*v+cx; val y=sin(a)*u+cos(a)*v+cy; for(j in -4..4)for(i in -4..4){ val px=x.toInt()+i; val py=y.toInt()+j; if(px in 0 until W&&py in 0 until H) img[py][px]+=(b*exp(-((px-x).pow(2)+(py-y).pow(2))/(2*1.3*1.3))).toFloat() } }
  val plane=k==5; return raw(800){x,y-> val hz=1000+100*sin(x/300.0); if(y>hz) 0.01+0.05*noise(x/12.0,y/12.0).pow(3) else 0.012+img[y][x]+(if(plane&&abs(y-300-x/8)<3) 0.4 else 0.0)} }
 val f=List(n){Triple(fr(it,1),pr(8.0,800),8000000000L)}
 for(st in listOf(false,true)){ val ms=MergeSession(MergeMode.NIGHT,n,false,0,Blend.AVERAGE,0.0,MergeOpts(stars=st)); val r=run(ms,f.map{Triple(it.first.copyOf(),it.second,it.third)},"night$st")
  val peak=stars.filter{it.second<850&&it.first in 50.0..1900.0&&it.second>50&&it.third>.2}.map{(a,b,c)-> var m=0f; for(j in -1..1)for(i in -1..1) m=max(m,r.img[b.toInt()+j][a.toInt()+i]); m/(c+.012)}.average()
  if(st) expect("night: star peaks",peak,0.6..1.1); expect("night: ground",rms(r,100,1200,1900,1500,1.0){x,y->0.01+0.05*noise(x/12.0,y/12.0).pow(3)},0.0..0.004)
  println("  stars=$st star peak kept ${"%.2f".format(peak)}  ground err ${"%.5f".format(rms(r,100,1200,1900,1500,1.0){x,y->0.01+0.05*noise(x/12.0,y/12.0).pow(3)})}  plane left ${"%.4f".format(mean(r,1000,424,1010,426)-0.012)}") } }
/** A lens that allows only 0.2 s: the photo should look like one of 4 s, with round stars. Compared with the same light in 5 frames of 4 s. */
const val ISO=800
fun shortNight(){ println("NIGHT, short frames"); val stars=List(400){Triple(R.nextDouble()*W,R.nextDouble()*900,0.05+0.4*R.nextDouble().pow(3))}
 fun fr(t:Double,part:Double):ShortArray{ val a=t*0.00015; val img=Array(H){FloatArray(W)}; val cx=300.0; val cy=2600.0
  for((sx,sy,b) in stars){ val u=sx-cx; val v=sy-cy; val x=cos(a)*u-sin(a)*v+cx; val y=sin(a)*u+cos(a)*v+cy; for(j in -4..4)for(i in -4..4){ val px=x.toInt()+i; val py=y.toInt()+j; if(px in 0 until W&&py in 0 until H) img[py][px]+=(b*exp(-((px-x).pow(2)+(py-y).pow(2))/(2*1.3*1.3))).toFloat() } }
  return raw(ISO){x,y-> part*(if(y>1000) 0.02+0.05*noise(x/12.0,y/12.0).pow(3) else 0.012+img[y][x])} }
 fun look(name:String,r:Res,k:Double){ val g=stars.filter{it.second in 50.0..850.0&&it.first in 60.0..1980.0&&it.third>.15}.map{(a,b,c)-> var m=0f; for(j in -1..1)for(i in -1..1) m=max(m,r.img[b.toInt()+j][a.toInt()+i]); m*k/(c+.012)}.average()
  if(k==1.0||name.endsWith("10")) expect("short night: star peaks",g,0.55..1.1); expect("short night: ground",mean(r,100,1200,1900,1500)*k,0.027..0.033)
  println("  $name: star peaks ${"%.2f".format(g)} (want ~0.9)  ground ${"%.4f".format(mean(r,100,1200,1900,1500)*k)} (want ${"%.4f".format(0.02+0.05*(0 until 3000).map{noise(R.nextDouble()*150,R.nextDouble()*25+100).pow(3)}.average())})  ground err ${"%.5f".format(rms(r,100,1200,1900,1500,k){x,y->0.02+0.05*noise(x/12.0,y/12.0).pow(3)})}  ISO ${r.p.iso} ${r.p.expS} s") }
 val n=100; val ev=2.0; val gain=20/4.0
 val sh=List(n){Triple(fr(it*0.2,0.05),pr(0.2,ISO),200000000L)}
 for(g in listOf(1,5,10)) look("$n x 0.2 s, bundles of $g",run(MergeSession(MergeMode.NIGHT,n,false,0,Blend.AVERAGE,ev,MergeOpts(stars=true,group=g,gain=gain)),sh.map{Triple(it.first.copyOf(),it.second,it.third)},"short$g"),4.0)
 look("5 x 4 s",run(MergeSession(MergeMode.NIGHT,5,false,0,Blend.AVERAGE,0.0,MergeOpts(stars=true)),List(5){Triple(fr(it*4.0,1.0),pr(4.0,ISO),4000000000L)},"long"),1.0) }
fun focus(){ println("FOCUS"); fun bl(s:Double,x:Int,y:Int):Double{ if(s<0.3) return scene(x+.0,y+.0); var a=0.0; var n=0; for(j in -2..2)for(i in -2..2){a+=scene(x+i*s/1.5,y+j*s/1.5);n++}; return a/n }
 val n=5; val fr=List(n){k-> val z=1+k*0.003; Triple(raw(200){x,y-> val rx=(x-W/2)/z+W/2; val ry=(y-H/2)/z+H/2; val d=ry/H*4; val s=abs(d-k)*2.2; if(s<0.3) scene(rx,ry) else {var a=0.0; for(j in -1..1)for(i in -1..1)a+=scene(rx+i*s,ry+j*s); a/9}},pr(0.01,200),10000000L)}
 val r=run(MergeSession(MergeMode.FOCUS,n,true,0,Blend.AVERAGE,0.0),fr.map{Triple(it.first.copyOf(),it.second,it.third)},"focus"); fun e(y:Int)="%.4f".format(rms(r,300,y,1700,y+120,1.0){a,b->scene(a+.0,b+.0)})
 val one=run(MergeSession(MergeMode.ND,1,false,0,Blend.AVERAGE,0.0),fr.take(1).map{Triple(it.first.copyOf(),it.second,it.third)}); fun e1(y:Int)="%.4f".format(rms(one,300,y,1700,y+120,1.0){a,b->scene(a+.0,b+.0)})
 for(y in listOf(500,900,1350)) expect("focus stack at row $y",rms(r,300,y,1700,y+120,1.0){a,b->scene(a+.0,b+.0)},0.0..rms(one,300,y,1700,y+120,1.0){a,b->scene(a+.0,b+.0)}*0.8)
 println("  error by height: stack ${listOf(50,500,900,1350).map{e(it)}}  first frame ${listOf(50,500,900,1350).map{e1(it)}}") }
fun detail(){ println("DETAIL"); fun sc(x:Double,y:Double):Double{ val t=if(x in 700.0..1300.0&&y in 500.0..1000.0){ val u=x-700; 0.3+0.25*cos(2*PI*(0.25*u+0.45*u*u/1200)) } else scene(x,y); return t }
 fun fr(dx:Double,dy:Double)=raw(100){x,y-> var a=0.0; for(j in 0..1)for(i in 0..1)a+=sc(x+dx+i*.5-.25,y+dy+j*.5-.25); a/4}
 val n=12; val f=List(n){k->Triple(fr(if(k==0)0.0 else R.nextDouble()*12-6,if(k==0)0.0 else R.nextDouble()*12-6),pr(0.01,100),10000000L)}
 val r=run(MergeSession(MergeMode.DETAIL,n,true,1,Blend.AVERAGE,0.0),f,"detail"); 
 // contrast of the frequency sweep at output rows
 fun con(c:Double):Double{ val x0=((700+600*c)*2).toInt(); var hi=0.0; var lo=0.0; val v=(x0-30 until x0+30).map{x->(1100..1900 step 40).map{r.img[it][x].toDouble()}.average()}; return (v.max()-v.min())/0.5 }
 println("  contrast at .30/.40/.50/.60 cycles per pixel: ${listOf(.11,.33,.55,.78).map{"%.2f".format(con(it))}}  size ${r.p.w}x${r.p.h}") 
 expect("detail: contrast at .40",con(.33),0.35..1.3); expect("detail: texture",rms(r,400,2200,3600,2900,1.0){x,y->sc((x+.5)/2-.5,(y+.5)/2-.5)},0.0..0.06)
 println("  texture err ${"%.4f".format(rms(r,400,2200,3600,2900,1.0){x,y->sc((x+.5)/2-.5,(y+.5)/2-.5)})}") }
/** JPG from RAW: files read back exactly, plain and packed; greys stay grey, colours right, noise lower. PICTURE=a.png also develops a real picture. */
fun develop(){ println("DEVELOP"); val nt=listOf(0.5,1.0,0.6)
 // colour of the scene: linear, 0..0.45
 val pic=System.getenv("PICTURE")?.let{javax.imageio.ImageIO.read(java.io.File(it))}
 fun col(x:Int,y:Int,c:Int):Double=if(pic!=null){ val p=pic.getRGB(min(x*pic.width/W,pic.width-1),min(y*pic.height/H,pic.height-1)) shr (16-8*c) and 255; (p/255.0).pow(2.2)*0.55 }
  else if(y<700) 0.18 else if(x<1000) 0.05+0.4*scene(x.toDouble(),y.toDouble()) else doubleArrayOf(0.30,0.08,0.05)[c]
 for(iso in listOf(100,3200)){ val cfa=intArrayOf(0,1,1,2); val (s,o)=nz(iso)
  val d=ShortArray(W*H){i->val x=i%W; val y=i/W; val c=cfa[(y and 1)*2+(x and 1)]; val v=min(1.0,col(x,y,c)*nt[c]); (64+(v+R.nextGaussian()*sqrt(s*v+o))*959).roundToInt().coerceIn(0,1023).toShort()}
  val p=pr(0.01,iso).copy(neutral=nt); val rd={y:Int,row:ShortArray->System.arraycopy(d,y*W,row,0,W)}
  var img:RawFile?=null
  for(pack in listOf(false,true)){ val f=java.io.File("build/tests/dev$pack.dng"); f.writeBytes(DngWriter.encode(p,pack,rd).bytes()); img=java.io.FileInputStream(f).channel.use{RawFile.read(it)}
   expect("develop: values changed in the file (packed: $pack)",d.indices.count{img.px[it]!=d[it]}.toDouble(),0.0..0.0) }
  for(half in listOf(false,true)){ val w=if(half)W/2 else W; val h=if(half)H/2 else H; val out=IntArray(w*h); val t=System.nanoTime(); Develop.pixels(img!!,half){y,n,a->System.arraycopy(a,0,out,y*w,n*w)}
   val ms=(System.nanoTime()-t)/1000000; val bi=java.awt.image.BufferedImage(w,h,1); bi.setRGB(0,0,w,h,out,0,w); javax.imageio.ImageIO.write(bi,"png",java.io.File("build/tests/develop$iso$half.png"))
   if(pic==null){ fun ch(x:Int,y:Int,c:Int):Double=((out[y*w+x] shr (16-8*c)) and 255).toDouble()
    val q=(h/8 until h/3).flatMap{y->(w/8 until w/2 step 3).map{x->DoubleArray(3){ch(x,y,it)}}}; val m=DoubleArray(3){c->q.map{it[c]}.average()}; val sd=sqrt(q.map{(it[1]-m[1]).pow(2)}.average()); val cs=sqrt(q.map{(it[0]-it[1]-m[0]+m[1]).pow(2)}.average())
    println("  ISO $iso half=$half: $ms ms, grey ${m.map{"%.1f".format(it)}}, noise ${"%.2f".format(sd)}, colour noise ${"%.2f".format(cs)}")
    expect("develop: grey is grey",max(abs(m[0]-m[1]),abs(m[2]-m[1])),0.0..2.0); expect("develop: noise",sd,0.0..(if(iso==100)2.5 else 14.0)); expect("develop: colour noise",cs,0.0..(if(iso==100)1.5 else 6.0)) } else println("  ISO $iso half=$half: $ms ms") } } }
/** Low noise by hand in the dark: every frame is shifted by a broken number of pixels, the first and some others are smeared by hand shake, lamps burn out. */
fun lowNoise(){ println("LOW NOISE"); val rn=java.util.Random(3); val iso=3200; val n=16
 fun sc(x:Double,y:Double):Double{ val b=0.004+0.03*noise(x/70,y/70).pow(2); if(x in 300.0..1700.0&&y in 300.0..1200.0){ val u=(x-300)%200; val v=(y-300)%180; if(u in 40.0..150.0&&v in 40.0..120.0) return if((u%28)<4) 0.02 else 0.22; if(abs((x*.6+y)%90-45)<2.2) return b+0.06 }
  return if(hypot((x%400)-200,(y%300)-20)<5) 1.4 else b }
 val shakes=List(n){k->Triple(if(k==0)0.0 else rn.nextGaussian()*9,if(k==0)0.0 else rn.nextGaussian()*9, when{ k==0->11.0; k%4==1->8.0; else->rn.nextDouble()*1.5})}
 val fr=shakes.map{(dx,dy,len)->raw(iso){x,y-> var a=0.0; val m=max(1,(len*1.0).roundToInt()); for(j in 0 until m) a+=min(1.2,sc(x+dx,y+dy+len*((j+.5)/m-.5))); min(1.0,a/m)}}
 // How much of the light and dark of the window bars is left (1 = all) and the noise of the dark sky. The place is found first, as the result lies like its reference frame.
 fun look(name:String,r:Res):Pair<Double,Double>{ var best=0.0; for(oy in -26..26 step 2) for(ox in -26..26){ var hi=0.0; var lo=0.0; var c=0; for(by in 0 until 4) for(bx in 1 until 6){ val x0=300+bx*200+40; val y0=300+by*180+70; for(y in y0 until y0+30 step 3) for(b in 1..3){ val q=(x0+(140-(40%28)+28*b-40)%112); val base=x0+0; val t=(28-(40%28))+28*(b-1)+2; lo+=r.img[y+oy][base+t+ox]; hi+=r.img[y+oy][base+t+14+ox]; c++ } }; best=max(best,(hi-lo)/c/0.20) }
  val sky=sqrt((0 until 40000).map{k-> val x=100+k%200; val y=1300+k/200; val d=r.img[y][x]-r.img[y][x+2]; d*d/2.0 }.average()); println("  $name: detail kept ${"%.2f".format(best)}  noise ${"%.5f".format(sky)}"); return best to sky }
 // Fine strokes across the shake: rows of the cross beams, sharpness as mean squared slope above the noise.
 fun slope(r:Res):Double{ var a=0.0; var c=0; for(y in 330 until 1150 step 2) for(x in 330 until 1650 step 2){ val d=(r.img[y+4][x]-r.img[y][x]).toDouble(); a+=d*d; c++ }; return a/c }
 val one=run(MergeSession(MergeMode.ND,1,false,0,Blend.AVERAGE,0.0),listOf(Triple(fr[2].copyOf(),pr(0.016,iso),16000000L))); look("one steady frame",one); println("  slope one steady frame ${"%.6f".format(slope(one))}")
 val r=run(MergeSession(MergeMode.CLEAN,n,true,1,Blend.AVERAGE,0.0),fr.map{Triple(it.copyOf(),pr(0.016,iso),16000000L)},"lownoise"); val (d,z)=look("merged",r); val sl=slope(r); println("  slope merged ${"%.6f".format(sl)}")
 val t=Array(H){y->FloatArray(W){x->min(1.0,sc(x+.0,y+.0)).toFloat()}}; println("  slope of the scene ${"%.6f".format(slope(Res(r.p,t)))}")
 println("  sharpness of the frames: "+fr.map{Sharp.of(it,W,H,pr(0.016,iso)).joinToString("/"){"%.0f".format(it)}})
 lowNoiseLimits(d,z,sl) }
/** Averaging must lower the noise to less than half of one frame and keep the fine contrast of the scene in spite of shaking hands. */
fun lowNoiseLimits(d:Double,z:Double,sl:Double){ expect("low noise: detail",d,0.9..1.1); expect("low noise: noise",z,0.0..0.019); expect("low noise: fine contrast",sl,0.0017..0.0026) }
fun main(a:Array<String>){ if("t" in a[0])trails(); if("h" in a[0])hdr(); if("n" in a[0]){ night(); shortNight() }; if("f" in a[0])focus(); if("d" in a[0])detail(); if("j" in a[0])develop(); if("c" in a[0])lowNoise()
 println(if(failed.isEmpty()) "All results within their limits" else "${failed.size} results outside their limits:\n"+failed.joinToString("\n")); System.exit(if(failed.isEmpty())0 else 1) }
