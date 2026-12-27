package com.tozyx.skybloom.client;

import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.engine.DesignSession;
import com.tozyx.skybloom.engine.ShellDesign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

import static com.tozyx.skybloom.engine.DesignSession.Action.*;

public final class DesignerScreen extends Screen {
    private static final int PAPER=0xffc6c6c6, INK=0xff303030, WHITE=0xffffffff, GOLD=0xffffd766;
    private static final String[] SHAPES={"球形","圆环","十字","棕榈"};
    private static final int[] SWATCHES={0xfff8dd,0xffce42,0xff8629,0xff3458,0xff65be,0xbd75ff,
        0x6465ff,0x319fff,0x33edff,0x30efac,0x99eb42,0xffffff};
    private static DesignerScreen last;
    private final DesignSession session;
    private final DesignViewport camera = new DesignViewport();
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable run) {
        boolean contains(double a,double b) { return a>=x && a<x+w && b>=y && b<y+h; }
    }
    private record Field(String label,String key,Number value,String step) {}
    private enum Dialog { VALUE, COLOR, IMPORT, EXPORT, REPLACE, NAME }
    private Dialog dialog;
    private enum Page { LAYERS, LAUNCH, SMOKE, FLASH }
    private Page page=Page.LAYERS;
    private boolean burstSmoke;
    private EditBox edit;
    private String label, notice="", error="", fileId="my_shell";
    private Consumer<String> submit;
    private List<String> files=List.of();
    private int fileScroll, treeScroll, propScroll, maxProp, mx,my,left,right,top,bottom,barLeft,barRight,barY;
    private boolean playing, orbit, seeking;
    private long clock, noticeUntil;
    private ShellDesign saved;

    private DesignerScreen(ShellDesign design) {
        super(Component.literal("SkyBloom"));
        session=new DesignSession(design);
        saved=design;
        camera.time=flight()+Math.min(32,session.burst().duration()*.55f);
    }

    public static int open() {
        Minecraft mc=Minecraft.getInstance();
        // Chat closes after executing the client command. Install the screen on the next client task.
        mc.tell(() -> {
            if (mc.level==null) return;
            if (last==null) {
                try { last=new DesignerScreen(DesignerFiles.read(DesignerFiles.file("saturn"))); }
                catch (Exception e) {
                    LogUtils.getLogger().warn("Cannot open default shell",e);
                    last=new DesignerScreen(DesignSession.blank());
                }
            }
            mc.setScreen(last);
        });
        return 1;
    }

    @Override protected void init() {
        left=Math.clamp(width/5,77,150);
        right=width-Math.clamp(width/4,124,177);
        top=26;
        bottom=height-Math.clamp(height/5,48,76);
        barLeft=65; barRight=width-9; barY=bottom+18;
        clock=System.nanoTime();
        orbit=seeking=false;
        if (dialog!=null) createInput(edit.getValue());
        reveal();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        camera.close();
        hits.clear();
        dialog=null;
        edit=null;
        playing=false;
    }

    private void info(String msg) { notice=msg; noticeUntil=System.nanoTime()+3500000000L; }
    private void guard(Runnable action) {
        try { action.run(); }
        catch (RuntimeException ex) {
            String msg=Objects.toString(ex.getMessage(),"参数无效");
            if (dialog!=null) error=msg; else info(msg);
        }
    }
    private void changed() {
        camera.time=Math.min(camera.time,duration()-.01f);
        reveal();
    }
    private int treeLines() { return Math.max(1,(bottom-top-78)/16); }
    private void reveal() {
        treeScroll=Math.clamp(treeScroll,Math.max(0,session.index()-treeLines()+1),session.index());
    }
    private void select(int index) {
        page=Page.LAYERS;
        session.select(index);
        propScroll=0;
        reveal();
        var row=session.row();
        if (camera.time<flight()+row.start() || camera.time>=flight()+row.start()+row.layer().life()+row.layer().trail())
            camera.time=flight()+row.start()+row.layer().life()*.52f;
    }

    private void panel(GuiGraphics g,int x,int y,int w,int h,int fill,boolean inset) {
        g.fill(x,y,x+w,y+h,0xff121212);
        g.fill(x+1,y+1,x+w-1,y+h-1,inset?0xff444444:WHITE);
        g.fill(x+2,y+2,x+w-1,y+h-1,inset?WHITE:0xff535353);
        g.fill(x+2,y+2,x+w-2,y+h-2,fill);
    }
    private void text(GuiGraphics g,String s,int x,int y,int limit,int color) {
        g.drawString(font,font.plainSubstrByWidth(s,Math.max(0,limit)),x,y,color,false);
    }
    private void center(GuiGraphics g,String s,int x,int y,int w,int color) {
        String t=font.plainSubstrByWidth(s,Math.max(0,w-2));
        g.drawString(font,t,x+(w-font.width(t))/2,y,color,true);
    }
    private void hit(int x,int y,int w,int h,Runnable action) {
        hits.add(new Hit(x,y,w,h,action));
    }
    private void button(GuiGraphics g,String s,int x,int y,int w,int h,Runnable action) {
        var area=new Hit(x,y,w,h,action);
        boolean hover=area.contains(mx,my);
        if (action!=null) hits.add(area);
        int bg=action==null?0xff535353:hover?0xff737eb1:0xff777777;
        g.fill(x,y,x+w,y+h,hover && action!=null?WHITE:0xff101010);
        g.fill(x+1,y+1,x+w-1,y+h-1,action==null?bg:0xffaaaaaa);
        g.fill(x+2,y+2,x+w-1,y+h-1,0xff383838);
        g.fill(x+2,y+2,x+w-2,y+h-2,bg);
        center(g,s,x,y+(h-8)/2,w,action==null?0xff999999:hover?GOLD:WHITE);
    }
    private void header(GuiGraphics g) {
        panel(g,2,2,width-4,22,PAPER,false);
        int x=width-7;
        String[] names={"关闭","试放","导出","导入","重做","撤销","新建"};
        Runnable[] acts={this::onClose,()->{ Preview.launchDesign(session.design()); onClose(); },
            this::exportFile,this::importFile,session.canRedo()?()->{session.redo();changed();}:null,
            session.canUndo()?()->{session.undo();changed();}:null,()->load(DesignSession.blank(),"my_shell")};
        int bw=Math.clamp((width-148)/7,25,47);
        for (int i=0;i<names.length;i++) {
            x-=bw;
            button(g,names[i],x,5,bw,16,acts[i]);
            x-=2;
        }
        text(g,"SkyBloom",8,9,54,0xff392445);
        String title=(session.design().equals(saved)?"":"* ")+session.design().name();
        text(g,title,60,9,x-61,INK);
        hit(5,5,x-6,16,this::rename);
    }

    private void rename() {
        ask(Dialog.NAME,"作品名称",session.design().name(),s->session.metadata(s,session.design().seed()));
    }

    private void tree(GuiGraphics g) {
        panel(g,2,top,left-3,bottom-top-2,PAPER,false);
        text(g,"烟花层级",8,top+6,left-14,INK);
        int w=left-13, y=top+19, h=treeLines()*16;
        panel(g,6,y-2,w+2,h+4,0xff313131,true);
        int end=Math.min(session.rows().size(),treeScroll+treeLines());
        for (int n=treeScroll;n<end;n++) {
            int index=n;
            var row=session.rows().get(n);
            var l=row.layer();
            int px=10+row.depth()*6, py=y+16*(n-treeScroll);
            boolean chosen=n==session.index();
            if (chosen || (mx>=8 && mx<left-7 && my>=py && my<py+16))
                g.fill(8,py,left-7,py+16,chosen?0xff59658d:0xff454545);
            if (chosen) g.fill(8,py,10,py+16,GOLD);
            if (row.depth()>0) {
                g.fill(px-4,py,px-3,py+9,0xff888888);
                g.fill(px-4,py+8,px,py+9,0xff888888);
            }
            g.fill(px+2,py+5,px+8,py+11,rgb(l.colors().get(l.colors().size()/2)));
            text(g,(n+1)+" "+SHAPES[l.shape().ordinal()],px+11,py+4,left-px-18,chosen?GOLD:WHITE);
            hit(8,py,w-2,16,()->select(index));
        }
        scrollMark(g,left-9,y,h,treeScroll,session.rows().size(),treeLines());
        String[] labels={"+ 层","+ 子","复制","删除","上移","下移"};
        var actions=DesignSession.Action.values();
        int half=(left-15)/2;
        for (int i=0;i<6;i++) {
            var action=actions[i];
            boolean disabled=(action==CHILD && session.row().depth()==2)
                || (action==DELETE && session.row().depth()==0 && session.design().layers().size()==1);
            button(g,labels[i],7+i%2*(half+2),bottom-57+i/2*17,half,16,disabled?null:()->{
                session.edit(action);
                select(session.index());
            });
        }
    }
    private void scrollMark(GuiGraphics g,int x,int y,int h,int offset,int total,int shown) {
        if (total<=shown) return;
        int size=Math.max(6,h*shown/total);
        int pos=y+(h-size)*offset/(total-shown);
        g.fill(x,y,x+2,y+h,0xff666666);
        g.fill(x,pos,x+2,pos+size,0xffefefef);
    }
    private int rgb(String color) { return 0xff000000 | Integer.parseInt(color.substring(1),16); }

    private List<Field> fields() {
        var l=session.row().layer();
        var list=new ArrayList<>(List.of(
            new Field("发光强度","glowIntensity",l.glowIntensity(),".1"),
            new Field("拖尾亮度","trailBrightness",l.trailBrightness(),".1"),
            new Field("余辉衰减","afterglowDecay",l.afterglowDecay(),".1"),
            new Field("数量","count",l.count(),"1"),new Field("速度","speed",l.speed(),".05"),
            new Field("延迟","delay",l.delay(),"1"),new Field("寿命","life",l.life(),"1"),
            new Field("拖尾","trail",l.trail(),"1"),new Field("重力","gravity",l.gravity(),".001"),
            new Field("留速","drag",l.drag(),".005"),new Field("大小","size",l.size(),".02"),
            new Field("俯仰","tilt",l.tilt(),"5"),new Field("旋转","roll",l.roll(),"5"),
            new Field("扰动","jitter",l.jitter(),".01")));
        if (l.child()!=null) {
            list.add(0,new Field("分裂","at",l.child().at(),"1"));
            list.add(1,new Field("间隔","every",l.child().every(),"1"));
            list.add(2,new Field("步角","spinStep",l.child().spinStep(),"5"));
        }
        list.add(new Field("种子","seed",session.design().seed(),"1"));
        return list;
    }
    private void value(Field f,String raw) {
        BigDecimal number=new BigDecimal(raw.trim());
        var flash=session.design().flash();
        if (f.key.contains(".")) {
            int split=f.key.indexOf('.');
            session.changeSection(f.key.substring(0,split),o->o.addProperty(f.key.substring(split+1),number));
            focusPage();
        }
        else if (f.key.equals("brightness")) session.flash(new ShellDesign.Flash(flash.color(),number.floatValue(),flash.duration()));
        else if (f.key.equals("duration")) {
            session.flash(new ShellDesign.Flash(flash.color(),flash.brightness(),number.intValueExact()));
            camera.time=flashTime();
        }
        else if (f.key.equals("seed")) session.metadata(session.design().name(),number.intValueExact());
        else session.change(o -> (o.has(f.key)?o:o.getAsJsonObject("child")).addProperty(f.key,number));
        changed();
    }
    private void step(Field f,int sign) {
        var increment=new BigDecimal(f.step).multiply(BigDecimal.valueOf(sign*(hasShiftDown()?10:1)));
        value(f,new BigDecimal(f.value.toString()).add(increment).toString());
    }
    private float flashTime() {
        return flight()+Math.min(18f, session.design().flash().duration()*.4f);
    }

    private void numeric(GuiGraphics g,int x,int y,int w,Field f) {
        String v=new BigDecimal(f.value.toString()).stripTrailingZeros().toPlainString();
        text(g,f.label,x,y+3,40,INK);
        button(g,"-",x+41,y,13,15,()->step(f,-1));
        button(g,"+",x+w-13,y,13,15,()->step(f,1));
        panel(g,x+55,y,w-69,15,0xff252525,true);
        center(g,v,x+57,y+4,w-73,WHITE);
        hit(x+55,y,w-69,15,()->ask(Dialog.VALUE,f.label+"   "+f.key,v,s->value(f,s)));
    }

    private void flashProperties(GuiGraphics g,int x,int w) {
        var d=session.design();
        var f=d.flash();
        String hex=String.format(Locale.ROOT,"#%06X",d.flashRgb());
        text(g,"整枚烟花 · 爆炸闪光",x,top+22,w,INK);
        int y=top+36;
        Runnable pick=()->ask(Dialog.COLOR,"闪光颜色  #RRGGBB",hex,raw->{
            String color=raw.startsWith("#")?raw:"#"+raw;
            session.flash(new ShellDesign.Flash(color,f.brightness(),f.duration()));
        });
        button(g,f.color().equals("auto")?"自动取色":hex,x+19,y,w-19,16,pick);
        panel(g,x,y,17,16,0xff000000|d.flashRgb(),true);
        hit(x,y,17,16,pick);
        numeric(g,x,top+56,w,new Field("闪光亮度","brightness",f.brightness(),".1"));
        numeric(g,x,top+73,w,new Field("持续刻数","duration",f.duration(),"1"));
        text(g,"持续 "+new BigDecimal(f.duration()).divide(BigDecimal.valueOf(20)).toPlainString()+" 秒",x,top+93,w,INK);
        button(g,"自动取色",x,top+106,w,15,f.color().equals("auto")?null:
            ()->session.flash(new ShellDesign.Flash("auto",f.brightness(),f.duration())));
        if (bottom-top>=144) button(g,"回放闪光",x,top+124,w,16,()->{
            camera.time=flight(); playing=true; clock=System.nanoTime();
        });
    }

    private void tab(GuiGraphics g,String text,int x,int w,boolean selected,Runnable action) {
        if (selected) {
            panel(g,x,top+2,w,15,0xff515e80,true);
            center(g,text,x,top+5,w,GOLD);
        } else button(g,text,x,top+2,w,15,action);
    }

    private int flight() { return session.preview().flight(); }

    private void focusPage() {
        playing=false;
        camera.time=switch(page) {
            case LAUNCH -> flight()*.63f;
            case SMOKE -> burstSmoke ? flight()+Math.min(38,session.design().burstSmoke().lifetime()*.35f) : flight()*.8f;
            case FLASH -> flashTime();
            case LAYERS -> flight()+session.row().start()+session.row().layer().life()*.5f;
        };
    }

    private void colorControl(GuiGraphics g,int x,int y,int w,String key,String field,String value,String fallback) {
        boolean auto=value.equals("auto");
        String hex=auto?fallback:value;
        Runnable pick=()->ask(Dialog.COLOR,"颜色  #RRGGBB",hex,raw->{
            String color=raw.startsWith("#")?raw:"#"+raw;
            session.changeSection(key,o->o.addProperty(field,color));
            focusPage();
        });
        panel(g,x,y,17,15,rgb(hex),true);
        hit(x,y,17,15,pick);
        button(g,auto?"自动颜色":hex,x+18,y,w-47,15,pick);
        button(g,"重置",x+w-28,y,28,15,auto?null:()->{
            session.changeSection(key,o->o.addProperty(field,"auto"));
            focusPage();
        });
    }

    private void launchProperties(GuiGraphics g,int x,int w) {
        var l=session.design().launch();
        text(g,"高度·格  速度·格/秒",x,top+21,w,INK);
        numeric(g,x,top+34,w,new Field("升空高度","launch.height",l.height(),"1"));
        numeric(g,x,top+50,w,new Field("平均速度","launch.speed",l.speed(),"1"));
        text(g,"用时 "+flight()+" 刻  "+(flight()/20f)+" 秒",x,top+69,w,INK);
        text(g,"升空拖尾",x,top+84,w,INK);
        colorControl(g,x,top+96,w,"launch","trailColor",l.trailColor(),"#FFDB68");
        numeric(g,x,top+113,w,new Field("拖尾亮度","launch.trailBrightness",l.trailBrightness(),".1"));
        if(bottom-top>=150)button(g,"回放升空",x,top+130,w,15,()->{
            camera.time=0;playing=true;clock=System.nanoTime();
        });
    }

    private void smokeProperties(GuiGraphics g,int x,int w) {
        tabSmoke(g,x,w/2-1,false);
        tabSmoke(g,x+w/2,w-w/2,true);
        var m=burstSmoke?session.design().burstSmoke():session.design().launchSmoke();
        String key=burstSmoke?"burstSmoke":"launchSmoke";
        colorControl(g,x,top+35,w,key,"color",m.color(),"#777783");
        var fields=List.of(new Field("烟雾数量",key+".count",m.count(),"1"),
            new Field("烟雾大小",key+".size",m.size(),".1"),
            new Field("不透明度",key+".opacity",m.opacity(),".01"),
            new Field("寿命刻数",key+".lifetime",m.lifetime(),"5"),
            new Field("扩散倍率",key+".spread",m.spread(),".1"),
            new Field("上浮速度",key+".rise",m.rise(),".01"),
            new Field("横向漂移",key+".drift",m.drift(),".01"));
        int rows=Math.max(1,(bottom-top-54)/16);
        maxProp=Math.max(0,fields.size()-rows);
        propScroll=Math.clamp(propScroll,0,maxProp);
        for(int i=0;i<rows && i+propScroll<fields.size();i++)
            numeric(g,x,top+51+i*16,w,fields.get(i+propScroll));
        scrollMark(g,width-7,top+51,rows*16,propScroll,fields.size(),rows);
    }

    private void tabSmoke(GuiGraphics g,int x,int w,boolean after) {
        String label=after?"爆炸后":"升空时";
        if (burstSmoke==after) {
            panel(g,x,top+18,w,15,0xff515e80,true);
            center(g,label,x,top+21,w,GOLD);
        } else button(g,label,x,top+18,w,15,()->{burstSmoke=after;propScroll=0;focusPage();});
    }

    private void properties(GuiGraphics g) {
        int x=right+6,w=width-right-14;
        panel(g,right+1,top,width-right-3,bottom-top-2,PAPER,false);
        String[] names={"图层","升空","烟雾","闪光"};
        for (var item:Page.values()) {
            int i=item.ordinal(), a=x+i*w/4;
            tab(g,names[i],a,x+(i+1)*w/4-a-1,page==item,()->{
                page=item; propScroll=0; focusPage();
            });
        }
        switch(page) {
            case FLASH -> {flashProperties(g,x,w); return;}
            case LAUNCH -> {launchProperties(g,x,w); return;}
            case SMOKE -> {smokeProperties(g,x,w); return;}
            case LAYERS -> {}
        }
        var layer=session.row().layer();
        int shape=layer.shape().ordinal();
        button(g,"花型  "+SHAPES[shape]+"  >",x,top+18,w,16,()->{
            session.change(o->o.addProperty("shape",ShellDesign.Shape.values()[(shape+1)%4].name()));
            changed();
        });
        var colors=layer.colors();
        int strip=w-30;
        for (int i=0;i<colors.size();i++) {
            int idx=i, a=x+i*strip/colors.size(), b=x+(i+1)*strip/colors.size();
            g.fill(a,top+37,b,top+50,mx>=a&&mx<b&&my>=top+37&&my<top+50?WHITE:0xff292929);
            g.fill(a+1,top+38,b,top+49,rgb(colors.get(i)));
            hit(a,top+37,b-a,13,()->ask(Dialog.COLOR,"色标 "+(idx+1)+"   #RRGGBB",colors.get(idx),v->{
                String hex=v.startsWith("#")?v:"#"+v;
                session.change(o->o.getAsJsonArray("colors").set(idx,new JsonPrimitive(hex)));
            }));
        }
        button(g,"+",x+w-29,top+36,14,15,colors.size()==16?null:()->session.change(o->o.getAsJsonArray("colors").add("#FFFFFF")));
        button(g,"-",x+w-14,top+36,14,15,colors.size()==2?null:()->session.change(o->o.getAsJsonArray("colors").remove(colors.size()-1)));
        var fields=fields();
        int rows=(bottom-top-60)/16;
        maxProp=Math.max(0,fields.size()-rows);
        propScroll=Math.clamp(propScroll,0,maxProp);
        for (int i=0;i<rows && i+propScroll<fields.size();i++) {
            var f=fields.get(i+propScroll);
            int y=top+54+i*16;
            numeric(g,x,y,w,f);
        }
        scrollMark(g,width-7,top+54,rows*16,propScroll,fields.size(),rows);
    }

    private void viewport(GuiGraphics g) {
        int x=left+3,w=right-left-6,y=top+2,h=bottom-top-6;
        panel(g,x-2,y-2,w+4,h+4,0xff0a0e1e,true);
        g.fillGradient(x,y,x+w,y+h,0xff050813,0xff171e36);
        Random stars=new Random(93);
        for(int i=0;i<w*h/430;i++) {
            int a=x+stars.nextInt(w),b=y+stars.nextInt(h);
            g.fill(a,b,a+1,b+1,i%5==0?0xff9999aa:0xff474d65);
        }
        var light=session.design().flash();
        float energy=light.energy(camera.time-flight());
        if (energy>0) {
            int tint=session.design().flashRgb();
            int alpha=Math.round(176*energy/(1+energy));
            g.fillGradient(x,y,x+w,y+h,(alpha<<24)|tint,((alpha/3)<<24)|tint);
        }
        camera.render(g,session.preview(),x,y,w,h);
        text(g,"3D  "+Math.round(camera.zoom*100)+"%",x+5,y+5,w-40,0xffb7c7e9);
        button(g,"复位",x+w-32,y+3,29,14,camera::reset);
        if (dialog==null && System.nanoTime()>=noticeUntil) center(g,w>132?"拖动旋转   滚轮缩放":"拖动旋转",x,y+h-13,w,0xffb0bbd4);
    }

    private int duration() {
        return Math.max(flight()+session.burst().duration(),session.preview().tailEnd());
    }
    private int at(float tick) {
        return barLeft+Math.round((barRight-barLeft)*tick/duration());
    }
    private void seek(double x) {
        playing=false;
        camera.time=(float)Math.clamp((x-barLeft)/(barRight-barLeft),0,1)*duration();
    }
    private void toggle() {
        if (camera.time>=duration()) camera.time=0;
        playing=!playing;
        clock=System.nanoTime();
    }
    private void timeline(GuiGraphics g) {
        panel(g,2,bottom,width-4,height-bottom-2,PAPER,false);
        button(g,playing?"暂停":"播放",7,bottom+5,33,16,this::toggle);
        button(g,"|<",42,bottom+5,19,16,()->{ camera.time=0;playing=false; });
        center(g,Math.round(camera.time)+" t",6,bottom+27,55,WHITE);
        int duration=duration();
        int step=Math.max(10,10*(int)Math.ceil(duration*3.6/(barRight-barLeft)));
        panel(g,barLeft-2,barY-2,barRight-barLeft+4,height-barY-3,0xff2e3039,true);
        for(int t=0;t<=duration;t+=step) {
            int pos=at(t);
            String stamp=(t/20f)+"s";
            if (pos+font.width(stamp)<=barRight) text(g,stamp,pos,bottom+5,barRight-pos,INK);
            g.fill(pos,barY,pos+1,height-7,0xff555763);
        }
        int available=height-7-barY;
        int lanes=Math.min(session.rows().size(),Math.max(1,available/5));
        int first=Math.max(0,session.index()-lanes+1);
        for(int i=0;i<lanes;i++) {
            var row=session.rows().get(i+first);
            var l=row.layer();
            int start=flight()+row.start();
            int a=at(start), b=at(start+l.life()), c=at(start+l.life()+l.trail());
            int y=barY+i*available/lanes+1;
            int h=Math.min(10,available/lanes-2);
            int color=rgb(l.colors().get(l.colors().size()/2));
            g.fill(a,y,Math.max(a+1,c),y+h,0xff000000 | ((color&0xfefefe)>>1));
            g.fill(a,y,Math.max(a+1,b),y+h,color);
            if (i+first==session.index()) g.fill(a,y,Math.max(a+1,b),y+1,WHITE);
        }
        int split=at(flight());
        String trail=session.design().launch().trailColor();
        int color=trail.equals("auto")?GOLD:rgb(trail);
        g.fill(barLeft,barY+1,split,barY+5,color);
        g.fill(split,barY,split+1,height-6,0xffc6c6c6);
        var d=session.design();
        if(d.launchSmoke().duration()>0) {
            g.fill(barLeft,barY+7,split,barY+10,0xff8792aa);
            g.fill(split,barY-2,at(flight()+d.launchSmoke().duration()),barY,0xff8792aa);
        }
        if(d.burstSmoke().duration()>0)g.fill(split,height-6,at(flight()+d.burstSmoke().duration()),height-4,0xff8792aa);
        if (page==Page.FLASH && d.flash().brightness()>0) {
            int end=at(flight()+session.design().flash().duration());
            g.fill(split,barY-3,end,barY,0xff000000|session.design().flashRgb());
        }
        int pos=at(camera.time);
        g.fill(pos,barY-4,pos+1,height-6,WHITE);
        g.fill(pos-2,barY-4,pos+3,barY,GOLD);
        hit(barLeft-2,bottom+3,barRight-barLeft+4,height-bottom-6,()->{seeking=true;seek(mx);});
    }

    private void load(ShellDesign design,String id) {
        session.load(design);
        fileId=id;
        page=Page.LAYERS;
        propScroll=treeScroll=0;
        camera.reset();
        playing=false;
        camera.time=flight()+Math.min(32,session.burst().duration()*.5f);
        changed();
    }
    private int boxWidth() { return Math.min(268,width-20); }
    private int boxHeight() { return dialog==Dialog.IMPORT?196:dialog==Dialog.COLOR?117:93; }
    private void createInput(String value) {
        int w=boxWidth(), x=(width-w)/2, y=(height-boxHeight())/2;
        edit=new EditBox(font,x+10,y+22,w-20,18,Component.literal(label));
        edit.setMaxLength(80);
        edit.setValue(value);
        edit.setFocused(true);
        edit.setHighlightPos(0);
    }
    private void ask(Dialog kind,String title,String value,Consumer<String> apply) {
        playing=false;
        orbit=seeking=false;
        dialog=kind; label=title; submit=apply;
        error="";
        createInput(value);
    }
    private void dismiss() { dialog=null;edit=null;error="";hits.clear(); }
    private void importFile() {
        files=DesignLibrary.ids();
        fileScroll=0;
        ask(Dialog.IMPORT,"导入 JSON   /   config/skybloom/shells","",id->{
            try {
                var design=DesignerFiles.read(DesignerFiles.file(id));
                load(design,id);
                saved=design;
                info("已导入 "+id+".json");
            } catch (java.io.IOException ex) { throw new IllegalArgumentException(ex.getMessage()); }
        });
    }
    private void exportFile() {
        ask(Dialog.EXPORT,"导出 JSON   /   文件名（不含 .json）",fileId,id->write(id,false));
    }
    private void write(String id,boolean replace) {
        var path=DesignerFiles.file(id);
        if (!replace && Files.exists(path)) {
            ask(Dialog.REPLACE,"文件已存在，确认覆盖？",id,s->write(id,true));
            edit.setEditable(false);
            return;
        }
        try {
            DesignerFiles.write(path,session.design(),replace);
            saved=session.design();
            fileId=id;
            info("已导出 "+id+".json");
        } catch (java.io.IOException ex) { throw new IllegalArgumentException(ex.getMessage()); }
    }
    private void accept() {
        guard(()->{
            Dialog current=dialog;
            submit.accept(edit.getValue().trim());
            if (dialog==current) { changed(); dismiss(); }
        });
    }
    @Override public void onFilesDrop(List<Path> paths) {
        if (paths.size()!=1) {info("请拖入一个 JSON 文件");return;}
        try {
            var path=paths.getFirst();
            var design=DesignerFiles.read(path);
            dismiss();
            load(design,"my_shell");
            info("已导入 "+path.getFileName());
        } catch (Exception ex) { dismiss(); info("导入失败 "+ex.getMessage()); }
    }
    private void modal(GuiGraphics g,float partial) {
        hits.clear();
        int w=boxWidth(),h=boxHeight(),x=(width-w)/2,y=(height-h)/2;
        g.fill(0,0,width,height,0xaf000000);
        panel(g,x,y,w,h,PAPER,false);
        text(g,label,x+10,y+8,w-20,INK);
        edit.render(g,mx,my,partial);
        if (dialog==Dialog.IMPORT) {
            for(int i=0;i<6 && fileScroll+i<files.size();i++) {
                String id=files.get(i+fileScroll);
                button(g,id+".json",x+10,y+45+i*17,w-22,16,()->{edit.setValue(id);accept();});
            }
            scrollMark(g,x+w-9,y+45,100,fileScroll,files.size(),6);
        } else if (dialog==Dialog.COLOR) {
            for(int i=0;i<SWATCHES.length;i++) {
                int px=x+10+i*20,c=SWATCHES[i];
                panel(g,px,y+46,19,17,0xff000000|c,true);
                hit(px,y+46,19,17,()->edit.setValue(String.format(Locale.ROOT,"#%06X",c)));
            }
        }
        text(g,error,x+9,y+h-42,w-18,0xff991111);
        button(g,"取消",x+9,y+h-26,(w-22)/2,19,this::dismiss);
        button(g,dialog==Dialog.REPLACE?"覆盖":"确定",x+w/2+2,y+h-26,(w-22)/2,19,this::accept);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        long now=System.nanoTime();
        if (playing) camera.time=(camera.time+(now-clock)*2e-8f)%duration();
        clock=now; mx=mouseX;my=mouseY;
        hits.clear();
        g.fill(0,0,width,height,0xff19191c);
        header(g);
        tree(g);
        properties(g);
        viewport(g);
        timeline(g);
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0,0,100);
        if (dialog!=null) modal(g,partial);
        else if (now<noticeUntil) {
            int w=Math.min(width-12,font.width(notice)+12);
            int x=(width-w)/2;
            g.fill(x,bottom-21,x+w,bottom-4,0xf0161322);
            text(g,notice,x+5,bottom-17,w-10,GOLD);
        }
        g.pose().popPose();
    }

    @Override public boolean mouseClicked(double x,double y,int key) {
        mx=(int)x; my=(int)y;
        if (dialog!=null && edit.mouseClicked(x,y,key)) return true;
        if (key!=0) return false;
        for (int i=hits.size()-1;i>=0;i--) {
            var hit=hits.get(i);
            if (hit.contains(x,y)) {
                if (y<top || dialog!=null || (x<=left && y>=bottom-57) || x>=right)
                    minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
                guard(hit.run);
                return true;
            }
        }
        if (dialog==null && x>left && x<right && y>top && y<bottom) orbit=true;
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int key,double dx,double dy) {
        if (dialog!=null) return edit.mouseDragged(x,y,key,dx,dy);
        if (seeking) seek(x);
        if (orbit) {
            camera.yaw+=dx*.014f;
            camera.pitch=Math.clamp(camera.pitch+(float)dy*.014f,-1.56f,1.56f);
        }
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int key) {
        orbit=seeking=false;
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        int change=dy>0?-1:1;
        if (dialog!=null) fileScroll=Math.clamp(fileScroll+change,0,Math.max(0,files.size()-6));
        else if (x<=left) treeScroll=Math.clamp(treeScroll+change,0,Math.max(0,session.rows().size()-treeLines()));
        else if (x>=right) propScroll=Math.clamp(propScroll+change,0,maxProp);
        else camera.zoom=Math.clamp(camera.zoom*(float)Math.pow(1.12,dy),.05f,8f);
        return true;
    }
    @Override public boolean charTyped(char c,int modifiers) {
        return dialog!=null && edit.charTyped(c,modifiers);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (dialog!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) dismiss();
            else if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) accept();
            else edit.keyPressed(key,scan,modifiers);
            return true;
        }
        if (key==GLFW.GLFW_KEY_SPACE) toggle();
        else if (key==GLFW.GLFW_KEY_LEFT || key==GLFW.GLFW_KEY_RIGHT) {
            playing=false;
            camera.time=Math.clamp(camera.time+(key==GLFW.GLFW_KEY_LEFT?-1:1),0f,(float)duration());
        } else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_Z) {session.undo();changed();}
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_Y) {session.redo();changed();}
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_S) exportFile();
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_O) importFile();
        else return super.keyPressed(key,scan,modifiers);
        return true;
    }
}

