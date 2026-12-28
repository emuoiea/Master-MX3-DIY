final class Buttons {
 long thumb=-1,blockedUntil;
 boolean top,muted,middle;
 static final int NONE=0,DOWN=1,UP=2,CANCEL=3,SWITCH=4,BACK=5;
 static boolean enter(long start,long end,boolean spoken,boolean cancelled){
   return start>0&&end>=start&&end-start<300&&!spoken&&!cancelled;
 }
 int read(byte[] b,long t) {
   if(b==null||b.length!=19||b[0]!=-1||b[1]!=9||b[2]!=0)return NONE;
   boolean c3=false,c4=false,m=false;
   for(int i=3;i<11;i+=2)if(b[i]==0){
     m|=(b[i+1]&255)==82;c3|=(b[i+1]&255)==195;c4|=(b[i+1]&255)==196;
   }
   boolean tap=m&&!middle;middle=m;
   boolean was=top; top=c4;
   if(t<blockedUntil){muted=c4;return NONE;}
   if(c3){
     if(thumb<0)thumb=t;
     muted=c4;
     return was?CANCEL:NONE;
   }
   if(thumb>=0){
     long dt=t-thumb;thumb=-1;muted=c4;
     if(dt>=0&&dt<800){blockedUntil=t+1200;return SWITCH;}
     return NONE;
   }
   if(muted){muted=c4;return NONE;}
   if(was==c4)return tap&&!c4?BACK:NONE;
   return c4?DOWN:UP;
 }
}
