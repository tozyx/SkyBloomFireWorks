package com.tozyx.skybloom.client.launch;

import com.tozyx.skybloom.launch.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import static com.tozyx.skybloom.client.UiText.tr;

public final class LauncherScreen extends AbstractContainerScreen<LauncherMenu> {
    private int selected;
    private final java.util.List<Button> aim=new java.util.ArrayList<>();
    private Button fill,minus,plus,order;

    public LauncherScreen(LauncherMenu menu,Inventory inv,Component title) {
        super(menu,inv,title);
        imageWidth=274;
        imageHeight=218;
    }

    private Button control(String label,int x,int y,int w,int op) {
        return addRenderableWidget(Button.builder(Component.literal(label),b-> {
            int id=op>=110?op:op*10+selected;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
        }).bounds(leftPos+x,topPos+y,w,16).build());
    }

    @Override protected void init() {
        super.init();
        aim.clear();
        if (menu.count==1) {
            for (int i=0;i<8;i++) aim.add(control(new String[]{"-5","-1","+1","+5","-15","-1","+1","+15"}[i],
                154+(i%4)*28,28+(i/4)*20,27,i));
            aim.add(control(tr("launcher.aim"),96,68,169,12));
            for (Button b:aim) b.visible=false;
        } else {
            fill=control(tr("launcher.fill"),96,54,169,10);
            order=control("",96,88,80,9);
            minus=control("-",180,88,18,110);
            plus=control("+",247,88,18,111);
        }
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        for (int i=0;i<menu.count;i++) {
            var slot=menu.getSlot(i);
            if (Math.abs(x-leftPos-slot.x-8)<12 && Math.abs(y-topPos-slot.y-8)<12) {
                selected=i;
                if (button==1 || Math.abs(x-leftPos-slot.x-8)>=8 || Math.abs(y-topPos-slot.y-8)>=8) return true;
            }
        }
        return super.mouseClicked(x,y,button);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        for (Button b:aim) b.visible=menu.adjustable();
        if (menu.count==9) {
            fill.active=menu.getSlot(selected).hasItem();
            order.setMessage(Component.literal(tr("launcher.order",tr(menu.order().label))));
            boolean timed=menu.order()!=FiringOrder.SALVO;
            minus.active=timed && menu.interval()>1;
            plus.active=timed && menu.interval()<100;
        }
        super.render(g,mx,my,partial);
        renderTooltip(g,mx,my);
    }

    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my) {
        int x=leftPos,y=topPos;
        g.fill(x,y,x+imageWidth,y+imageHeight,0xff121c2b);
        g.fill(x,y,x+imageWidth,y+2,0xffffc16b);
        g.fill(x+7,y+24,x+imageWidth-7,y+109,0xff1b2a40);
        for (int i=0;i<menu.slots.size();i++) {
            var slot=menu.getSlot(i);
            int a=x+slot.x,b=y+slot.y,r=i<menu.count?3:1;
            g.fill(a-r,b-r,a+16+r,b+16+r,i==selected?0xffffc16b:0xff40536a);
            g.fill(a,b,a+16,b+16,0xff101824);
            if (i<menu.count && !slot.hasItem())
                g.drawCenteredString(font,Integer.toString(i+1),a+8,b+4,0xff8095af);
        }
    }

    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {
        int gold=0xffffd18a, white=0xffe2edf8;
        g.drawString(font,title,10,9,gold);
        var stack=menu.getSlot(selected).getItem();
        String name=stack.isEmpty()?tr("launcher.empty"):stack.getHoverName().getString();
        g.drawString(font,font.plainSubstrByWidth(tr("launcher.tube",selected+1,name),164),96,9,white);
        if (menu.adjustable()) {
            g.drawString(font,tr("launcher.tilt")+menu.tilt()+"°",97,32,white);
            g.drawString(font,tr("launcher.yaw")+menu.yaw()+"°",97,52,white);
            g.drawString(font,tr("launcher.directions"),97,93,gold);
        } else if (menu.count==9) {
            g.drawString(font,tr("launcher.box"),97,34,white);
            g.drawString(font,tr("launcher.timing"),97,75,gold);
            g.drawCenteredString(font,menu.order()==FiringOrder.SALVO?tr("launcher.together"):menu.interval()+tr("launcher.ticks"),222,92,gold);
        } else {
            g.drawString(font,tr("launcher.single"),97,47,gold);
            g.drawString(font,tr("launcher.adjustable"),97,68,white);
        }
        g.drawCenteredString(font,menu.count==9?tr("launcher.box_help"):
            menu.adjustable()?tr("launcher.aim_help"):tr("launcher.help"),137,116,0xffa4c7e2);
    }
}
