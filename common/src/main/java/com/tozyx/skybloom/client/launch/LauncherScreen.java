package com.tozyx.skybloom.client.launch;

import com.tozyx.skybloom.launch.*;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import static com.tozyx.skybloom.client.UiText.tr;

public final class LauncherScreen extends AbstractContainerScreen<LauncherMenu> {
    private static final int INK=0xff404040;
    private static final int FIELD_X=117, FIELD_Y=86, FIELD_W=127, FIELD_H=18;
    private int selected;
    private boolean dragging;
    private double startX;
    private int startTicks, previewTicks;
    private static final int TILT_X=154,YAW_X=230,DIAL_Y=60,RADIUS=24;
    private Button aim;
    private int dial,previewAngle;
    private Button fill,minus,plus,order,save;
    private net.minecraft.client.gui.components.EditBox nameField;
    private String savedName;

    public LauncherScreen(LauncherMenu menu,Inventory inv,Component title) {
        super(menu,inv,title);
        imageWidth=274;
        imageHeight=218;
    }

    private Button control(String label,int x,int y,int w,int op) {
        return addRenderableWidget(Button.builder(Component.literal(label),b-> {
            int id=op==LauncherMenu.FILL?op+selected:op;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
        }).bounds(leftPos+x,topPos+y,w,16).build());
    }

    @Override protected void init() {
        super.init();
        dial=0;
        dragging=false;
        if (menu.count==1) {
            aim=control(tr("launcher.aim"),119,88,76,LauncherMenu.FACE_PLAYER);
            aim.visible=false;
        } else {
            if (savedName==null) savedName=title.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents
                ? title.getString() : "";
            String draft=nameField==null ? savedName : nameField.getValue();
            nameField=addRenderableWidget(new net.minecraft.client.gui.components.EditBox(font,leftPos+96,topPos+6,
                120,16,Component.literal(tr("launcher.name"))));
            nameField.setMaxLength(LauncherMenu.NAME_LIMIT);
            nameField.setHint(Component.literal(tr("launcher.name")));
            nameField.setValue(draft);
            save=addRenderableWidget(Button.builder(Component.literal(tr("launcher.save")),b->saveName())
                .bounds(leftPos+219,topPos+6,46,16).build());
            fill=control(tr("launcher.fill"),96,44,169,LauncherMenu.FILL);
            order=control("",96,65,169,LauncherMenu.ORDER);
            minus=step("-",96,-1);
            plus=step("+",247,1);
        }
    }

    private void saveName() {
        if (menu.sealed()) return;
        savedName=nameField.getValue().strip();
        nameField.setValue(savedName);
        LauncherMenu.sendRename.accept(new LauncherMenu.Rename(menu.containerId,savedName));
        setFocused(null);
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (nameField!=null && nameField.isFocused()) {
            if (key==257 || key==335) { saveName(); return true; }
            if (key==256) { nameField.setValue(savedName); setFocused(null); return true; }
            nameField.keyPressed(key,scan,mods);
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }

    private Button step(String label,int x,int delta) {
        return addRenderableWidget(Button.builder(Component.literal(label),b->sendInterval(menu.interval()+delta))
            .bounds(leftPos+x,topPos+FIELD_Y,18,FIELD_H).build());
    }

    private void sendInterval(int ticks) {
        if (menu.order()!=FiringOrder.SALVO && ticks!=menu.interval()
                && ticks>=FiringOrder.MIN_INTERVAL && ticks<=FiringOrder.MAX_INTERVAL)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,ticks-FiringOrder.MIN_INTERVAL);
    }

    private boolean overInterval(double x,double y) {
        return menu.count==LauncherMenu.BOX_SLOTS && !menu.sealed() && menu.order()!=FiringOrder.SALVO
            && x>=leftPos+FIELD_X && x<leftPos+FIELD_X+FIELD_W
            && y>=topPos+FIELD_Y && y<topPos+FIELD_Y+FIELD_H;
    }

    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (dial!=0 && button==0) {
            updateDial(x,y);
            return true;
        }
        if (!dragging || button!=0) return super.mouseDragged(x,y,button,dx,dy);
        previewTicks=Math.clamp(startTicks+Math.round((x-startX)*(FiringOrder.MAX_INTERVAL-
            FiringOrder.MIN_INTERVAL)/FIELD_W),FiringOrder.MIN_INTERVAL,FiringOrder.MAX_INTERVAL);
        return true;
    }

    @Override public boolean mouseReleased(double x,double y,int button) {
        if (dial!=0 && button==0) {
            if (dial==TILT_X && previewAngle!=menu.tilt()) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,previewAngle);
            } else if (dial==YAW_X && previewAngle!=menu.yaw()) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,LauncherMenu.SECTOR+previewAngle/60);
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,LauncherMenu.DEGREE+previewAngle%60);
            }
            dial=0;
            return true;
        }
        if (!dragging || button!=0) return super.mouseReleased(x,y,button);
        dragging=false;
        if (previewTicks!=startTicks) sendInterval(previewTicks);
        return true;
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button==0 && menu.adjustable()) {
            int center=x-leftPos<(TILT_X+YAW_X)/2?TILT_X:YAW_X;
            if (Math.hypot(x-leftPos-center,y-topPos-DIAL_Y)<=RADIUS+5) {
                dial=center;
                previewAngle=dial==TILT_X?menu.tilt():menu.yaw();
                updateDial(x,y);
                return true;
            }
        }
        if (button==0 && overInterval(x,y)) {
            dragging=true;
            startX=x;
            startTicks=previewTicks=menu.interval();
            return true;
        }
        for (int i=0;i<menu.count;i++) {
            var slot=menu.getSlot(i);
            if (Math.abs(x-leftPos-slot.x-8)<10 && Math.abs(y-topPos-slot.y-8)<10) {
                selected=i;
                if (button==1 || Math.abs(x-leftPos-slot.x-8)>=8 || Math.abs(y-topPos-slot.y-8)>=8) return true;
            }
        }
        return super.mouseClicked(x,y,button);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if (aim!=null) aim.visible=menu.adjustable();
        if (menu.count==LauncherMenu.BOX_SLOTS) {
            boolean editable=!menu.sealed();
            nameField.setEditable(editable);
            nameField.active=editable;
            save.active=editable && !nameField.getValue().equals(savedName);
            order.active=editable;
            fill.active=editable && menu.getSlot(selected).hasItem();
            order.setMessage(Component.literal(tr("launcher.order",tr(menu.order().label))));
            boolean timed=menu.order()!=FiringOrder.SALVO;
            if (!timed) dragging=false;
            minus.active=editable && timed && menu.interval()>FiringOrder.MIN_INTERVAL;
            plus.active=editable && timed && menu.interval()<FiringOrder.MAX_INTERVAL;
        }
        super.render(g,mx,my,partial);
        renderTooltip(g,mx,my);
    }

    private void updateDial(double x,double y) {
        double dx=x-leftPos-dial,dy=y-topPos-DIAL_Y;
        if (dx*dx+dy*dy<9) return;
        double degrees=Math.toDegrees(Math.atan2(dx,-dy));
        int step=hasShiftDown()?15:1;
        if (dial==TILT_X) {
            double value=(Math.clamp(degrees,-90,90)+90)/4;
            previewAngle=(int)Math.round(value/step)*step;
        } else {
            previewAngle=Math.floorMod((int)Math.round((degrees+180)/step)*step,360);
        }
    }

    private void drawDial(GuiGraphics g,int cx,int angle,boolean tilt) {
        if (dial==cx) angle=previewAngle;
        String text=tr(tilt?"launcher.tilt":"launcher.yaw")+angle+"°";
        g.drawString(font,text,cx-font.width(text)/2,17,INK,false);
        int edge=dial==cx?0xffffda68:0xff373737;
        for (int y=-RADIUS;y<=RADIUS;y++) {
            int w=(int)Math.sqrt(RADIUS*RADIUS-y*y);
            g.fill(cx-w,DIAL_Y+y,cx+w+1,DIAL_Y+y+1,y>0?0xffffffff:edge);
            if (w>1 && Math.abs(y)<RADIUS-1)
                g.fill(cx-w+1,DIAL_Y+y,cx+w,DIAL_Y+y+1,0xff252525);
        }
        int ticks=tilt?9:24;
        for (int i=0;i<=(tilt?ticks:ticks-1);i++) {
            double a=tilt?Math.toRadians(i*20-90):Math.TAU*i/ticks;
            int size=i%(tilt?3:6)==0?2:1;
            int x=cx+(int)Math.round(Math.sin(a)*20),y=DIAL_Y-(int)Math.round(Math.cos(a)*20);
            g.fill(x,y,x+size,y+size,size==2?0xffffffff:0xffaaaaaa);
        }
        double a=Math.toRadians(tilt?angle*4-90:angle+180);
        for (int i=0;i<=17;i++) {
            int x=cx+(int)Math.round(Math.sin(a)*i),y=DIAL_Y-(int)Math.round(Math.cos(a)*i);
            g.fill(x,y,x+2,y+2,0xffffda68);
        }
        g.fill(cx-1,DIAL_Y-1,cx+2,DIAL_Y+2,0xffffffff);
        if (tilt) {
            g.drawCenteredString(font,"0°",cx-10,DIAL_Y+7,0xffffffff);
            g.drawCenteredString(font,"45°",cx+8,DIAL_Y+7,0xffffffff);
        } else {
            compass(g,"north",cx,DIAL_Y-30);
            compass(g,"south",cx,DIAL_Y+31);
            compass(g,"west",cx-31,DIAL_Y);
            compass(g,"east",cx+31,DIAL_Y);
        }
    }

    private void compass(GuiGraphics g,String key,int x,int y) {
        String text=tr("launcher."+key);
        g.drawString(font,text,x-font.width(text)/2,y-4,INK,false);
    }

    private static void bevel(GuiGraphics g,int x,int y,int w,int h,int light,int dark,int face) {
        g.fill(x,y,x+w,y+h,dark);
        g.fill(x,y,x+w-1,y+h-1,light);
        g.fill(x+1,y+1,x+w-1,y+h-1,face);
    }

    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my) {
        int x=leftPos,y=topPos;
        g.fill(x+2,y,x+imageWidth-2,y+imageHeight,0xff000000);
        g.fill(x,y+2,x+imageWidth,y+imageHeight-2,0xff000000);
        bevel(g,x+1,y+1,imageWidth-2,imageHeight-2,0xffffffff,0xff555555,0xffc6c6c6);
        bevel(g,x+2,y+2,imageWidth-4,imageHeight-4,0xffffffff,0xff555555,0xffc6c6c6);
        for (int i=0;i<menu.slots.size();i++) {
            var slot=menu.getSlot(i);
            int a=x+slot.x,b=y+slot.y;
            if (i==selected && menu.count>1) g.fill(a-2,b-2,a+18,b+18,0xff704b14);
            bevel(g,a-1,b-1,18,18,0xff373737,0xffffffff,0xff8b8b8b);
            if (i<menu.count && !slot.hasItem()) {
                String number=Integer.toString(i+1);
                g.drawString(font,number,a+8-font.width(number)/2,b+4,INK,false);
            }
        }
        if (menu.adjustable()) previewTube(g,x+32,y+20,84);
        if (menu.count==LauncherMenu.BOX_SLOTS) {
            int a=x+FIELD_X,b=y+FIELD_Y;
            boolean timed=menu.order()!=FiringOrder.SALVO;
            boolean active=dragging || overInterval(mx,my);
            int ticks=dragging?previewTicks:menu.interval();
            bevel(g,a,b,FIELD_W,FIELD_H,active?0xffffffff:0xff373737,0xffffffff,0xff242424);
            if (timed) {
                int width=(FIELD_W-2)*(ticks-FiringOrder.MIN_INTERVAL)/(FiringOrder.MAX_INTERVAL-FiringOrder.MIN_INTERVAL);
                if (width>0) g.fill(a+1,b+1,a+1+width,b+FIELD_H-1,active?0xff52678d:0xff464f63);
            }
            String label=timed?tr("launcher.timing",String.format(java.util.Locale.ROOT,"%.2f",ticks/20.0)):
                tr("launcher.together");
            g.drawCenteredString(font,label,a+FIELD_W/2,b+5,timed?0xffffffff:0xffaaaaaa);
        }
    }

    private void previewTube(GuiGraphics g,int x,int y,int side) {
        bevel(g,x,y,side,side,0xff373737,0xffffffff,0xff37393e);
        if (minecraft.level==null || minecraft.player==null) return;
        var pos=menu.tubePosition();
        if (!(minecraft.level.getBlockEntity(pos) instanceof LauncherEntity tube) || !tube.isAdjustable()
                || !(minecraft.getBlockEntityRenderDispatcher().getRenderer(tube) instanceof BoxCaps renderer)) return;

        // Use the player-to-block sightline, independent of crosshair and third-person camera.
        Vec3 eye=minecraft.player.getEyePosition().subtract(Vec3.atCenterOf(pos));
        double horizontal=Math.hypot(eye.x,eye.z);
        float bearing=horizontal<1e-5f?-minecraft.player.getYRot()-180:
            (float)Math.toDegrees(Math.atan2(eye.x,eye.z));
        float elevation=(float)Math.toDegrees(Math.atan2(eye.y,horizontal));
        int yaw=dial==YAW_X?previewAngle:menu.yaw();
        int tilt=dial==TILT_X?previewAngle:menu.tilt();

        // Fixed framing keeps the base stationary while the barrel sweeps through 45 degrees.
        float scale=(side-6)*.49f;
        g.flush();
        g.enableScissor(x+1,y+1,x+side-1,y+side-1);
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(x+side*.5,y+side*.5,100);
            pose.scale(scale,-scale,scale);
            pose.mulPose(Axis.XP.rotationDegrees(elevation));
            pose.mulPose(Axis.YP.rotationDegrees(-bearing));
            pose.translate(-.5,-.5,-.5);
            renderer.preview(tube,yaw,tilt,menu.getSlot(0).hasItem(),pose,g.bufferSource());
            g.flush();
        } finally {
            pose.popPose();
            g.disableScissor();
        }
    }

    private void label(GuiGraphics g,String value,int x,int y,int width) {
        g.drawString(font,font.plainSubstrByWidth(value,width),x,y,INK,false);
    }

    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {
        if (menu.count==1) g.drawString(font,title,10,9,INK,false);
        else label(g,tr(menu.sealed()?"launcher.sealed":"launcher.title"),10,10,80);
        g.drawString(font,playerInventoryTitle,56,125,INK,false);
        var stack=menu.getSlot(selected).getItem();
        String name=stack.isEmpty()?tr("launcher.empty"):stack.getHoverName().getString();
        if (menu.adjustable()) {
            int nameX=18+font.width(title);
            label(g,name,nameX,7,Math.max(0,264-nameX));
            drawDial(g,TILT_X,menu.tilt(),true);
            drawDial(g,YAW_X,menu.yaw(),false);
        } else {
            if (menu.count==1) label(g,tr("launcher.tube",1,name),36,32,226);
            else label(g,tr("launcher.tube",selected+1,name),96,28,169);
        }
        if (menu.count==1 && !menu.adjustable()) {
            label(g,tr("launcher.single"),36,51,226);
            label(g,tr("launcher.adjustable"),36,72,226);
        }
        String help=menu.count==LauncherMenu.BOX_SLOTS?tr(menu.sealed()?"launcher.sealed_help":"launcher.box_help"):
            menu.adjustable()?tr("launcher.aim_help"):tr("launcher.help");
        g.drawString(font,help,(imageWidth-font.width(help))/2,112,INK,false);
    }
}
