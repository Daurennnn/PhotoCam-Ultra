package com.photocamultra
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import java.io.File
fun film(b:BufferedImage,l:Look,fx:FilmFx?):BufferedImage{ val o=BufferedImage(b.width,b.height,1); o.setRGB(0,0,b.width,b.height,b.getRGB(0,0,b.width,b.height,null,0,b.width),0,b.width)
 FilmPrint(o.width,o.height,if(l.isNone)null else l.cube,fx,intArrayOf(0,0,o.width,o.height),{y,n,p->synchronized(o){o.getRGB(0,y,o.width,n,p,0,o.width)}},{y,n,p->synchronized(o){o.setRGB(0,y,o.width,n,p,0,o.width)}}).run(); return o }
fun main(){ 
 // identity check
 val id=CubeLut("i",33,FloatArray(33*33*33*3){k-> val c=k%3; val i=k/3; (if(c==0)i%33 else if(c==1)i/33%33 else i/1089)/32f}); val r=java.util.Random(1); val px=IntArray(64*64){r.nextInt() or (0xff shl 24)}; val q=px.copyOf(); FilmPrint(64,64,id,null,intArrayOf(0,0,64,64),{y,n,p->System.arraycopy(px,y*64,p,0,n*64)},{y,n,p->System.arraycopy(p,0,q,y*64,n*64)}).run()
 println("identity max diff "+px.indices.maxOf{i->listOf(16,8,0).maxOf{Math.abs((px[i] shr it and 255)-(q[i] shr it and 255))}})
 val a=listOf("astronaut","coffee","night").map{ImageIO.read(File("build/tests/$it.png"))}; val W=300; 
 val ls=Look.values(); val cols=8; val cw=W; val ch=300
 val sheet=BufferedImage(cols*(cw+4),((ls.size+cols-1)/cols)*(ch*3/2+22),1); val g=sheet.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
 ls.forEachIndexed{i,l-> val fx=FilmFx(l.grain,l.coarse,l.halation,l.glow,l.vignette,seed=5).takeIf{!it.isNone}; val x=i%cols*(cw+4); val y=i/cols*(ch*3/2+22)
  g.drawImage(film(a[0],l,fx),x,y,cw,ch,null); g.drawImage(film(a[1],l,fx),x,y+ch,cw/2,ch/2,null); g.drawImage(film(a[2],l,fx),x+cw/2,y+ch,cw/2,ch/2,null); g.drawString(l.label,x+6,y+ch*3/2+15) }
 ImageIO.write(sheet,"png",File("build/tests/sheet.png"))
 val big=BufferedImage(4080,3060,1); val gb=big.createGraphics(); gb.drawImage(a[2],0,0,4080,3060,null); repeat(2){val t=System.nanoTime(); film(big,Look.NIGHT_800T,FilmFx(38,1.2f,78,26,10,40,35,"",3)); println("12 MP with everything: ${(System.nanoTime()-t)/1000000} ms")}
 val n=film(a[2],Look.NIGHT_800T,FilmFx(38,1.2f,78,26,10,seed=3)); ImageIO.write(n,"png",File("build/tests/n800.png")); ImageIO.write(film(a[0],Look.PORTRAIT_400,FilmFx(34,1f,14,20,20,60,50,"",9)),"png",File("build/tests/fxall.png")); System.exit(0) }
