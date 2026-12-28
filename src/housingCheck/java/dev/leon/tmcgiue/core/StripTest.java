package dev.leon.tmcgiue.core;

import java.util.*;
/** Checks leashes and lines (Strips, MeshCache): their form, that resting ones are not sent again, the limits per frame; and which renderer versions are taken. */
public final class StripTest {
  static void ok(boolean b,String m){if(!b)throw new AssertionError(m);}
  public static void main(String[] a){
    ok(BridgeVersion.where("0.3.3",BridgeVersion.RENDERER_MIN,BridgeVersion.RENDERER_BELOW)==0,"renderer 0.3.3 taken");
    for(String v:new String[]{"0.2.9","0.3.0","0.3.1","0.3.2","","0.3"}) ok(BridgeVersion.where(v,BridgeVersion.RENDERER_MIN,BridgeVersion.RENDERER_BELOW)<0,"renderer '"+v+"' refused");
    for(String v:new String[]{"0.3.4","0.4.0","1.0.0"}) ok(BridgeVersion.where(v,BridgeVersion.RENDERER_MIN,BridgeVersion.RENDERER_BELOW)>0,"renderer "+v+" refused");
    float[] id={1,0,0,0,0,1,0,0,0,0,1,0,5,6,7,1};
    for(float[] d:new float[][]{{3,1,2},{3,-2,0},{0,3,0},{0,0,0}}) for(boolean slack:new boolean[]{true,false}){
      NeutralMesh s=Strips.leash(id,d[0],d[1],d[2],slack); ok(s.vertexCount==100,"100 vertices");
      List<NeutralMesh> r=Strips.ribbon(s); int q=0; for(NeutralMesh m:r) q+=m.vertexCount/4; ok(r.size()==2&&q==49,"2 shades, 49 quads "+Arrays.toString(d));
      // middle of the end pair is the holder, of the first pair the entity
      float ex=(s.positions[3*48]+s.positions[3*49])/2-5, ey=(s.positions[3*48+1]+s.positions[3*49+1])/2-6, ez=(s.positions[3*48+2]+s.positions[3*49+2])/2-7;
      ok(Math.abs(ex-d[0])<1e-4&&Math.abs(ey-d[1]-.025)<1e-4&&Math.abs(ez-d[2])<1e-4,"ends at the holder");
    }
    List<Object[]> calls=new ArrayList<>(); int[] next={0};
    MeshCache c=new MeshCache((i,n,data,col,f,x,y,z)->{calls.add(new Object[]{i,n,data,col,f}); return i<0?next[0]++:i;});
    // 70 moving leashes: all get updated each frame up to 64 leashes, a surface is not kept waiting
    for(int frame=0;frame<3;frame++){ calls.clear(); c.beginFrame(); int shown=0;
      for(int l=0;l<70;l++){int k=0; for(NeutralMesh m:Strips.ribbon(Strips.leash(id,3+frame*.1f,1,l*.1f,true))) if(c.place(l*2L+k++,m)!=null) shown++;}
      MeshBuilder b=new MeshBuilder(8); b.begin(false); b.vertex(0,0,0);b.vertex(1+frame,0,0);b.vertex(1+frame,1,0);b.vertex(0,1,0); ok(c.place(9999,b.build())!=null,"surface shown");
      c.endFrame(); ok(shown==128,"64 leashes shown"); ok(calls.size()==129,"128 leash updates + 1"); }
    calls.clear(); c.beginFrame(); for(int l=0;l<20;l++){int k=0; for(NeutralMesh m:Strips.ribbon(Strips.leash(id,3.2f,1,l*.1f,true))) c.place(l*2L+k++,m);} ok(calls.isEmpty(),"a leash that rests is not sent again"); c.endFrame();
    // line strip of 17 points, and pairs
    MeshBuilder b=new MeshBuilder(100); b.beginVertices(); for(int i=0;i<=16;i++){b.vertex(i*.1f,i*i*.01f,0); b.color(0xFF000000);} NeutralMesh l=Strips.lines(b.build(),true); ok(l.vertexCount==32,"16 segments");
    calls.clear(); c.beginFrame(); MeshCache.Placed p=c.place(5,l); Object[] o=calls.get(0); ok((int)o[1]==16&&((float[])o[2]).length==16*23&&((int[])o[3]).length==64&&(int)o[4]==3&&p.color()==-1,"line shape");
    for(float f:(float[])o[2]) ok2(Float.isFinite(f));
    ok(Strips.lineFlags(1920,1f)==(1|0x200|0x2000|10<<16),"2.5 px at 1920"); ok((Strips.lineFlags(2560,.5f)>>16)==7,"2560 at half");
    b.beginVertices(); b.vertex(Float.NaN,0,0); b.vertex(1,0,0); ok(Strips.lines(b.build(),false)==null,"NaN dropped"); ok(Strips.lines(null,true)==null&&Strips.ribbon(null).isEmpty(),"null");
    System.out.println("StripTest: all passed");
  }
  static void ok2(boolean b){if(!b)throw new RuntimeException();}
}
