#include <linux/uinput.h>
#include <sys/ioctl.h>
#include <fcntl.h>
#include <stdio.h>
#include <unistd.h>
#include <string.h>
#include <poll.h>
#include <time.h>
#include <errno.h>
#include <sys/file.h>
#include <stdlib.h>
static int v;
static void emit(int type,int code,int val){
 struct input_event e={.type=type,.code=code,.value=val};
 if(write(v,&e,sizeof e)!=sizeof e){perror("emit");exit(2);}
}
static void syncer(){emit(EV_SYN,SYN_REPORT,0);}
#define SET(t,k) if(ioctl(v,t,k)<0){perror(#t);exit(3);}
static void setup(){
 v=open("/dev/uinput",O_WRONLY|O_NONBLOCK);
 if(v<0){perror("uinput");exit(1);}
 SET(UI_SET_EVBIT,EV_KEY)
 for(int i=BTN_LEFT;i<=BTN_TASK+8;i++){SET(UI_SET_KEYBIT,i)}
 SET(UI_SET_EVBIT,EV_REL)
 int codes[]={0,1,6,8,11,12};
 for(int i=0;i<6;i++){SET(UI_SET_RELBIT,codes[i])}
 struct uinput_user_dev d={.name="MX3 Switch Pointer",.id={BUS_VIRTUAL,0x46d,0xb023,1}};
 if(write(v,&d,sizeof d)!=sizeof d||ioctl(v,UI_DEV_CREATE)<0){perror("create");exit(4);}
}

#include <sys/prctl.h>
#include <signal.h>
static int findmouse(){
 int found=-1;
 for(int i=0;i<64;i++){
  char p[64],name[128]={};
  snprintf(p,sizeof p,"/dev/input/event%d",i);
  int fd=open(p,O_RDONLY|O_NONBLOCK);
  if(fd<0)continue;
  struct input_id id={0};
  if(ioctl(fd,EVIOCGID,&id)==0 && id.bustype==BUS_BLUETOOTH &&
     id.vendor==0x046d && id.product==0xb023 &&
     ioctl(fd,EVIOCGNAME(sizeof name),name)>0&&!strcmp(name,"MX Master 3 Mouse")){
   if(found>=0){close(fd);close(found);return -1;}
   found=fd;continue;
  }
  close(fd);
 }
 return found;
}
static long now(){
 struct timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return t.tv_sec*1000000+t.tv_nsec/1000;
}
static int pending=-1,blocked=0,active=0,mask=0,dx=0,dy=0;
static long start;
static void flushkey(){
 if(pending>=0){emit(EV_KEY,BTN_LEFT+pending,1);syncer();pending=-1;}
}
static int due(long t){
 if(pending>=0&&t-start>=120000)flushkey();
 if(active&&t-start>=800000){active=0;blocked=1;}
 return 0;
}
static int handle(int k,int down,long t){
 due(t); /* Always consume the release, including at the switch deadline. */
 if(down)mask|=1<<k;else mask&=~(1<<k);
 if(blocked){if(!mask)blocked=0;return 0;}
 if(active){
  if(!down){
   active=0;blocked=mask!=0;puts("SWITCH");
  }
  return 0;
 }
 if(down&&pending>=0&&pending!=k){active=1;pending=-1;start=t;return 0;}
 if(down&&mask==(1<<k)){pending=k;start=t;dx=dy=0;return 0;}
 int quick=(!down&&pending==k);
 flushkey();
 // Give the VR compositor one frame between the press and release of a tap.
 if(quick)usleep(18000);
 emit(EV_KEY,BTN_LEFT+k,down);return 0;
}
int main(int argc,char**argv){
 setbuf(stdout,NULL);
 if(prctl(PR_SET_PDEATHSIG,SIGTERM)<0||getppid()==1)return 9;
 if(argc>1&&!strcmp(argv[1],"test")){setup();puts("OK");return 0;}
 int fd;
 while((fd=findmouse())<0)usleep(450000);
 puts("FOUND");
 int clockid=CLOCK_MONOTONIC;
 if(ioctl(fd,EVIOCSCLOCKID,&clockid)<0){perror("clock");return 6;}
 setup();usleep(250000);
 unsigned char bits[128]={};
 if(ioctl(fd,EVIOCGKEY(sizeof bits),bits)<0||bits[BTN_LEFT/8])return 5;
 struct input_event e;

 while(read(fd,&e,sizeof e)>0){}
 if(ioctl(fd,EVIOCGRAB,1)<0){perror("grab");return 7;}
 puts("READY");
 struct pollfd p={fd,POLLIN,0};
 for(;;){
  int ms=-1;
  if(pending>=0||active){long wait=start+(active?800000:120000)-now();ms=wait<=0?0:(wait+999)/1000;}
  int ret=poll(&p,1,ms);
  if(ret<0&&errno==EINTR)continue;
  if(ret<0||p.revents&(POLLERR|POLLHUP|POLLNVAL))break;
  if(!ret){due(now());continue;}
  while(read(fd,&e,sizeof e)==sizeof e){
   if(e.type==EV_KEY&&(e.code==BTN_LEFT||e.code==BTN_RIGHT)){
    handle(e.code-BTN_LEFT,e.value,e.time.tv_sec*1000000L+e.time.tv_usec);continue;
   }
   if(e.type==EV_REL&&pending>=0){
    if(e.code==REL_X)dx+=e.value;else if(e.code==REL_Y)dy+=e.value;
    if(abs(dx)>=3||abs(dy)>=3||e.code>1)flushkey();
   }
   if(e.type==EV_KEY)flushkey();
   if(e.type==EV_MSC)continue;
   if(e.type==EV_SYN&&e.code==SYN_DROPPED){if(!mask)continue;return 8;}
   emit(e.type,e.code,e.value);
  }
 }
 close(fd);close(v);puts("OFFLINE");return 0;
}


