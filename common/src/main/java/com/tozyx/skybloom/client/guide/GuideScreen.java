package com.tozyx.skybloom.client.guide;

import com.tozyx.skybloom.client.editor.DesignerScreen;
import com.tozyx.skybloom.client.editor.DesignViewport;
import com.tozyx.skybloom.gameplay.GameplayView;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import static com.tozyx.skybloom.client.guide.GuideArticle.*;
import static com.tozyx.skybloom.client.guide.GuideIndex.*;

final class GuideScreen extends Screen {
    private record Entry(String group,String key,String label) {}
    private record Visit(String key,int scroll) {}
    private record Hit(int x,int y,int w,int h,Runnable action) {
        boolean contains(double a,double b) { return a>=x && a<x+w && b>=y && b<y+h; }
    }
    private final Screen parent;
    private final AbstractContainerMenu original;
    private final GuideIndex index;
    private final List<Hit> hits=new ArrayList<>();
    private final List<Entry> rows=new ArrayList<>();
    private final Set<String> expanded=new HashSet<>();
    private final Deque<Visit> back=new ArrayDeque<>(), forward=new ArrayDeque<>();
    private EditBox search;
    private GuideArticle article;
    private DesignViewport camera;
    private int scale;
    private String current,query="";
    private int x,y,w,h,side,body,bodyWidth,top,available,navOffset,scroll,mx,my;
    private boolean rotating,favoritesOnly,saveFailed;
    private String tooltip;
    private ItemStack ingredient;

    GuideScreen(Screen parent,ItemStack source) {
        super(Component.translatable("item.skybloom.guide_book"));
        this.parent=parent;
        original=net.minecraft.client.Minecraft.getInstance().player.containerMenu;
        index=new GuideIndex(source);
        current=index.start;
        expanded.add(index.pages.get(current).group());
    }

    @Override protected void init() {
        scale=minecraft.getWindow().getGuiScale()<=1 && width>=960 && height>=600 ? 2 : 1;
        w=Math.min(width/scale-8,700);
        h=Math.min(height/scale-8,470);
        x=(width/scale-w)/2;
        y=(height/scale-h)/2;
        side=Math.clamp(w/3,98,200);
        body=x+side+10;
        bodyWidth=w-side-21;
        top=y+51;
        available=h-59;
        search=addWidget(new EditBox(font,x+7,y+29,side-14,16,Component.literal(tr("search"))));
        search.setHint(Component.literal(tr("search")));
        search.setMaxLength(64);
        search.setValue(query);
        search.setResponder(value->{ query=value; navOffset=0; rebuild(); });
        rebuild();
        reveal();
        layout();
    }

    private void layout() {
        var page=index.pages.get(current);
        if (camera==null && page.design()!=null) camera=new DesignViewport();
        if (camera!=null) camera.reset();
        article=new GuideArticle(index,page,bodyWidth,available,camera);
        scroll=Math.clamp(scroll,0,maxScroll());
        rotating=false;
    }
    private int maxScroll() { return Math.max(0,article.height-available); }
    private int capacity() { return Math.max(1,available/15); }
    private void rebuild() {
        rows.clear();
        String filter=query.strip().toLowerCase(Locale.ROOT);
        if (favoritesOnly) {
            for (String key:index.bookmarks.entries.keySet()) {
                var page=index.pages.get(key);
                if (page!=null && index.search.get(key).contains(filter))
                    rows.add(new Entry(page.group(),key,page.title()));
            }
            navOffset=Math.clamp(navOffset,0,Math.max(0,rows.size()-capacity()));
            return;
        }
        String group="";
        for (var page:index.pages.values()) {
            if (!filter.isEmpty() && !index.search.get(page.key()).contains(filter)) continue;
            boolean open=!filter.isEmpty() || expanded.contains(page.group());
            if (!page.group().equals(group)) {
                group=page.group();
                rows.add(new Entry(group,null,(open?"-  ":"+  ")+tr(group)));
            }
            if (open) rows.add(new Entry(group,page.key(),page.title()));
        }
        navOffset=Math.clamp(navOffset,0,Math.max(0,rows.size()-capacity()));
    }
    private void reveal() {
        for (int i=0;i<rows.size();i++) if (current.equals(rows.get(i).key)) {
            navOffset=Math.clamp(navOffset,Math.max(0,i-capacity()+1),i);
            return;
        }
    }
    private void visit(Visit visit) {
        current=visit.key;
        if (!index.bookmarks.entries.containsKey(current)) favoritesOnly=false;
        scroll=visit.scroll;
        expanded.add(index.pages.get(current).group());
        if (!query.isEmpty() && !index.search.get(current).contains(query.strip().toLowerCase(Locale.ROOT))) search.setValue("");
        rebuild();
        reveal();
        layout();
    }
    private void go(String key) {
        if (current.equals(key)) {
            expanded.add(index.pages.get(key).group());
            rebuild(); reveal(); scroll=0;
            return;
        }
        back.push(new Visit(current,scroll));
        if (back.size()>64) back.removeLast();
        forward.clear();
        visit(new Visit(key,0));
    }
    private void history(Deque<Visit> from,Deque<Visit> to) {
        if (from.isEmpty()) return;
        to.push(new Visit(current,scroll));
        visit(from.pop());
    }
    private void button(GuiGraphics g,String text,int left,int up,int width,Runnable action) {
        var hit=new Hit(left,up,width,16,action);
        boolean hover=action!=null && hit.contains(mx,my);
        g.fill(left,up,left+width,up+16,hover?0xff405978:0xff233249);
        String fit=font.plainSubstrByWidth(text,width-4);
        g.drawCenteredString(font,fit,left+width/2,up+4,action==null?0xff627289:hover?GOLD:INK);
        if (hover && !fit.equals(text)) tooltip=text;
        if (action!=null) hits.add(hit);
    }
    private void bar(GuiGraphics g,int left,int start,int length,int offset,int maximum) {
        if (maximum<=0) return;
        int size=Math.max(8,length*length/(length+maximum));
        int at=start+(length-size)*offset/maximum;
        g.fill(left,start,left+2,start+length,0xff24344a);
        g.fill(left,at,left+2,at+size,0xff779ec2);
    }
    private void navigation(GuiGraphics g,float partial) {
        int up=y+5;
        button(g,"<",x+6,up,18,back.isEmpty()?null:()->history(back,forward));
        button(g,">",x+26,up,18,forward.isEmpty()?null:()->history(forward,back));
        button(g,tr("home"),x+46,up,side-52,()->{favoritesOnly=false;search.setValue("");go("guide_book");reveal();});
        boolean saved=index.bookmarks.entries.containsKey(current);
        String folder=tr(favoritesOnly?"contents":"bookmarks");
        int folderWidth=Math.max(48,font.width(folder)+12);
        int folderX=x+w-folderWidth-26;
        int markX=folderX-22;
        g.drawString(font,font.plainSubstrByWidth(title.getString(),markX-body-4),body,up+4,GOLD,false);
        button(g,"",markX,up,19,()->{
            saveFailed=!index.bookmarks.toggle(current,index.pages.get(current).title(),index.snapshots.get(current));
            rebuild();
        });
        boolean overMark=mx>=markX && mx<markX+19 && my>=up && my<up+16;
        int color=saved || overMark?GOLD:INK;
        int bx=markX+5,by=up+3;
        g.fill(bx,by,bx+9,by+8,color);
        for (int i=0;i<3;i++) {
            g.fill(bx,by+8+i,bx+3-i,by+9+i,color);
            g.fill(bx+6+i,by+8+i,bx+9,by+9+i,color);
        }
        if (!saved) g.fill(bx+1,by+1,bx+8,by+7,overMark?0xff405978:0xff233249);
        if (overMark) tooltip=tr(saveFailed?"save_failed":saved?"remove_bookmark":"add_bookmark");
        button(g,folder,folderX,up,folderWidth,()->{
            favoritesOnly=!favoritesOnly;
            search.setValue("");
            navOffset=0;
            rebuild();
            reveal();
        });
        button(g,"X",x+w-23,up,18,this::onClose);
        search.render(g,mx,my,partial);
        if (rows.isEmpty()) g.drawString(font,tr(favoritesOnly && query.isBlank()?"no_bookmarks":"empty"),x+9,top+3,MUTED,false);
        for (int i=0;i<capacity() && i+navOffset<rows.size();i++) {
            Entry row=rows.get(i+navOffset);
            int ry=top+i*15;
            boolean group=row.key==null, selected=current.equals(row.key);
            var hit=new Hit(x+4,ry,side-9,15,()->{
                if (!group) go(row.key);
                else {
                    if (!query.isEmpty()) search.setValue("");
                    if (!expanded.add(row.group)) expanded.remove(row.group);
                    rebuild();
                }
            });
            hits.add(hit);
            boolean hover=hit.contains(mx,my);
            if (selected || hover) g.fill(x+4,ry,x+side-5,ry+15,selected?0xff324e69:0xff253549);
            if (selected) g.fill(x+4,ry,x+6,ry+15,GOLD);
            int pad=group?9:17;
            String text=font.plainSubstrByWidth(row.label,side-pad-8);
            if (hover && !text.equals(row.label)) tooltip=row.label;
            g.drawString(font,text,x+pad,ry+3,group?GOLD:selected?INK:MUTED,false);
        }
        bar(g,x+side-3,top,capacity()*15,navOffset*15,Math.max(0,rows.size()-capacity())*15);
    }

    private boolean overPreview(double ax,double ay) {
        return article.design!=null && ax>=body && ax<body+bodyWidth && ay>=top && ay<top+article.previewHeight-scroll;
    }
    private void content(GuiGraphics g) {
        String title=article.page.title();
        int inset=article.icon.isEmpty()?0:21;
        if (inset!=0) g.renderItem(article.icon,body,y+27);
        String fit=font.plainSubstrByWidth(title,bodyWidth-inset);
        g.drawString(font,fit,body+inset,y+33,GOLD,false);
        if (!title.equals(fit) && mx>=body && my>=y+28 && my<top) tooltip=title;
        g.fill(body,y+45,body+bodyWidth,y+46,0xff364865);
        int origin=top-scroll;
        g.enableScissor(body*scale,top*scale,(body+bodyWidth)*scale,(top+available)*scale);
        try {
            if (article.design!=null) {
                if (scroll<article.previewHeight) article.drawPreview(g,body,origin,scale);
                int row=origin+article.previewHeight+2;
                if (row>=top) {
                    int quarter=bodyWidth/4;
                    button(g,tr("replay"),body,row,quarter,article::replay);
                    button(g,tr("import"),body+quarter+2,row,bodyWidth-quarter-2,
                        ()->DesignerScreen.importRecipe(article.design));
                }
            }
            if (article.block!=null && scroll<article.block.size) {
                article.block.draw(g,body+bodyWidth-article.block.size-2,origin);
            }
            for (var card:article.recipes) {
                int row=origin+card.y;
                if (row+card.height<=top || row>=top+available) continue;
                var hover=card.draw(g,font,body,row,bodyWidth,mx,my>=top && my<top+available?my:Integer.MIN_VALUE);
                if (hover!=null) ingredient=hover;
            }
            for (var line:article.lines) {
                int row=origin+line.y();
                if (row+17<top) continue;
                if (row>=top+available) break;
                boolean hover=mx>=body && mx<body+bodyWidth && my>=top && my<top+available
                    && my>=row && my<row+12;
                if (line.link()!=null) {
                    if (hover) g.fill(body,row,body+bodyWidth,row+12,0xff273c53);
                    int start=Math.max(row,top),end=Math.min(row+12,top+available);
                    if (end>start) hits.add(new Hit(body,start,bodyWidth,end-start,()->go(line.link())));
                }
                g.drawString(font,line.text(),body+1,row+1,hover && line.link()!=null?GOLD:line.color(),false);
            }
            g.flush();
        } finally { g.disableScissor(); }
        bar(g,x+w-5,top,available,scroll,maxScroll());
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        if (minecraft.player==null) return;
        if (article.rules!=GameplayView.client || article.creative!=minecraft.player.isCreative()) layout();
        mx=mouseX/scale; my=mouseY/scale; hits.clear(); tooltip=null; ingredient=null;
        g.fill(0,0,width,height,0xad050812);
        g.pose().pushPose();
        g.pose().scale(scale,scale,1);
        try {
            drawBook(g,partial);
        } finally {
            g.pose().popPose();
        }
        if (ingredient!=null) g.renderTooltip(font,ingredient,mouseX,mouseY);
        else if (tooltip!=null) g.renderTooltip(font,Component.literal(tooltip),mouseX,mouseY);
    }

    private void drawBook(GuiGraphics g,float partial) {
        g.fill(x-1,y-1,x+w+1,y+h+1,0xff50627a);
        g.fill(x,y,x+w,y+h,0xff101a2b);
        g.fill(x,y+25,x+side,y+h,0xff152236);
        g.fill(x,y+24,x+w,y+25,0xff50627a);
        navigation(g,partial);
        content(g);
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        x/=scale; y/=scale;
        if (button==3 || button==4) {
            if (button==3) history(back,forward); else history(forward,back);
            return true;
        }
        if (search.isMouseOver(x,y)) return super.mouseClicked(x,y,button);
        setFocused(null);
        if (button!=0) return false;
        if (x>=body && x<body+bodyWidth && y>=top && y<top+available) {
            for (var card:article.recipes) {
                String link=card.linkAt(x-body,y-top+scroll-card.y,bodyWidth);
                if (link!=null && !current.equals(link)) { go(link); return true; }
            }
        }
        for (var hit:hits) if (hit.contains(x,y)) { hit.action.run(); return true; }
        rotating=overPreview(x,y);
        return rotating;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (!rotating || article.design==null) return super.mouseDragged(x/scale,y/scale,button,dx/scale,dy/scale);
        camera.rotate(dx/scale,dy/scale);
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        rotating=false;
        return super.mouseReleased(x/scale,y/scale,button);
    }
    @Override public boolean mouseScrolled(double ax,double ay,double dx,double dy) {
        ax/=scale; ay/=scale;
        if (dy==0) return false;
        int step=(int)Math.copySign(Math.max(1,Math.round(Math.abs(dy)*2)),dy);
        if (ax<x+side) navOffset=Math.clamp(navOffset-step,0,Math.max(0,rows.size()-capacity()));
        else if (overPreview(ax,ay) && !hasShiftDown()) camera.zoom(dy);
        else scroll=Math.clamp(scroll-step*13,0,maxScroll());
        return true;
    }
    @Override public boolean keyPressed(int code,int scan,int mods) {
        if (code==GLFW.GLFW_KEY_ESCAPE && search.isFocused()) {
            search.setValue(""); setFocused(null); return true;
        }
        if (hasControlDown() && code==GLFW.GLFW_KEY_F) { setFocused(search); return true; }
        if (!search.isFocused()) {
            if (code==GLFW.GLFW_KEY_BACKSPACE || (hasAltDown() && code==GLFW.GLFW_KEY_LEFT)) { history(back,forward); return true; }
            if (hasAltDown() && code==GLFW.GLFW_KEY_RIGHT) { history(forward,back); return true; }
            if (code==GLFW.GLFW_KEY_PAGE_DOWN || code==GLFW.GLFW_KEY_PAGE_UP) {
                scroll=Math.clamp(scroll+(code==GLFW.GLFW_KEY_PAGE_DOWN?1:-1)*(available-12),0,maxScroll());
                return true;
            }
        }
        return super.keyPressed(code,scan,mods);
    }
    @Override public void onClose() {
        minecraft.setScreen(minecraft.player!=null && minecraft.player.containerMenu==original?parent:null);
    }
    @Override public void removed() {
        hits.clear();
        article=null;
        ingredient=null;
        rotating=false;
        if (camera!=null) {
            camera.close();
            camera=null;
        }
    }
    @Override public boolean isPauseScreen() { return false; }
}
