package com.tozyx.skybloom.client.editor;

import com.tozyx.skybloom.engine.Palette;
import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.editor.PresetLibrary.Kind;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.engine.DesignSession;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.gameplay.GameplayView;
import com.tozyx.skybloom.gameplay.Research;
import com.tozyx.skybloom.gameplay.RankRules;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.crafting.ShellCost;
import com.tozyx.skybloom.crafting.FlameColor;
import net.minecraft.world.item.ItemStack;
import com.tozyx.skybloom.crafting.TableMenu;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.world.entity.player.Inventory;
import com.tozyx.skybloom.item.ShellData;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import static com.tozyx.skybloom.client.UiText.tr;
import static com.tozyx.skybloom.engine.DesignSession.Action.*;

public class DesignerScreen extends Screen {
    private static final int PAPER=0xffc6c6c6, INK=0xff303030, WHITE=0xffffffff, GOLD=0xffffd766;
    private static final String[] SHAPES={"editor.sphere","editor.ring","editor.cross","editor.palm","editor.fan","editor.cluster","editor.wreath","editor.canopy","editor.fountain","editor.nebula"};
    private static final String[] STARS={"editor.plain","editor.willow","editor.twinkle","editor.bees","editor.shift","editor.crackle"};
    private static ShellDesign.Layer copiedLayer;
    private static final int[] SWATCHES={0xfff8dd,0xffce42,0xff8629,0xff3458,0xff65be,0xbd75ff,
        0x6465ff,0x319fff,0x33edff,0x30efac,0x99eb42,0xffffff};
    private static DesignSession project;
    private static ShellDesign saved;
    private ShellCost cost;
    private int costPage;
    private ShellDesign.Casing craftCasing;
    private final DesignSession session;
    private final DesignViewport camera = new DesignViewport();
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable run) {
        boolean contains(double a,double b) { return a>=x && a<x+w && b>=y && b<y+h; }
    }
    private record Field(String label,String key,Number value,String step) {
        boolean angle() { return key.equals("tilt") || key.equals("roll") || key.equals("spinStep"); }
    }
    private enum Dialog { VALUE, COLOR, IMPORT, EXPORT, REPLACE, NAME, CRAFT, RANK, LIBRARY }
    private enum Section {
        STAR("editor.star_traits"), BASIC("editor.basic"), MOTION("editor.motion"), LIGHT("editor.glow"), SPLIT("editor.split_group"),
        FLIGHT("editor.flight"), LIFT_LIGHT("editor.lift_trail"), SMOKE("editor.smoke_style"), DRIFT("editor.smoke_motion"), FLASH("editor.flash_group"),
        NEBULA("editor.nebula"), ACCENTS("editor.ac.options"),
        FLICKER("editor.ac.flicker"), MIXED("editor.ac.mixed"), SHED("editor.ac.shed");
        final String label;
        Section(String label) { this.label=label; }
    }
    private final EnumSet<Section> folded=EnumSet.noneOf(Section.class);
    private final PresetLibrary library=new PresetLibrary(Minecraft.getInstance().gameDirectory.toPath());
    private final Map<String,List<String>> swatchCache=new HashMap<>();
    private Kind browsing;
    private DesignSession.Placement placement=DesignSession.Placement.AFTER;
    private static final int[] QUANTITIES={4,8,12,16,32,64};
    private Dialog dialog;
    private enum Page { LAYERS, LAUNCH, SMOKE, FLASH }
    private Page page=Page.LAYERS;
    private boolean burstSmoke;
    private EditBox edit;
    private String label, notice="", error="", hoverText;
    private Consumer<String> submit;
    private List<String> files=List.of();
    private int fileScroll, treeScroll, propScroll, maxProp, mx,my,left,right,top,bottom,barLeft,barRight,barY;
    private boolean playing, orbit, seeking;
    private long clock, noticeUntil;

    private DesignerScreen(Component title) {
        super(title);
        if (project == null) {
            try { saved = DesignLibrary.read("@saturn"); }
            catch (Exception e) {
                LogUtils.getLogger().warn("Cannot open default shell",e);
                saved = DesignSession.blank(tr("editor.untitled"));
            }
            var player=Minecraft.getInstance().player;
            if (player!=null && !player.isCreative() && (Research.required(saved) & ~GameplayView.client.unlocked())!=0)
                saved=DesignSession.blank(tr("editor.untitled"));
            project = new DesignSession(saved);
        }
        session = project;
        camera.time=flight()+Math.min(32,session.burst().duration()*.55f);
    }

    public static final class TableScreen extends DesignerScreen implements MenuAccess<TableMenu> {
        private final TableMenu menu;

        public TableScreen(TableMenu menu, Inventory inventory, Component title) {
            super(title);
            this.menu = menu;
        }

        @Override public TableMenu getMenu() { return menu; }

        @Override public void onClose() {
            if (minecraft.player != null && minecraft.player.containerMenu == menu)
                minecraft.player.closeContainer();
            else super.onClose();
        }
    }

    public static void importRecipe(ShellDesign design) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        mc.tell(() -> {
            if (player == null || player != mc.player) return;
            if (player.containerMenu != player.inventoryMenu && !(player.containerMenu instanceof TableMenu))
                player.closeContainer();
            if (project == null) {
                saved = design;
                project = new DesignSession(design);
            }
            DesignerScreen screen = player.containerMenu instanceof TableMenu menu
                ? new TableScreen(menu,player.getInventory(),Component.translatable("block.skybloom.firework_table"))
                : new DesignerScreen(Component.translatable("item.skybloom.designer"));
            mc.setScreen(screen);
            if (!design.equals(project.design())) screen.load(design);
            if (screen.requiresTable()) screen.info(Component.translatable("recipe.skybloom.pending").getString());
        });
    }

    private boolean requiresTable() {
        return !(this instanceof TableScreen) && !minecraft.player.isCreative() && GameplayView.client.table();
    }

    public static int open() {
        Minecraft mc=Minecraft.getInstance();
        mc.tell(() -> {
            if (mc.player == null) return;
            if (!mc.player.isCreative() && GameplayView.client.table()) {
                mc.player.displayClientMessage(Component.translatable("message.skybloom.table"),true);
                return;
            }
            mc.setScreen(new DesignerScreen(Component.translatable("item.skybloom.designer")));
        });
        return 1;
    }

    private float uiScale=1;
    private int canvasWidth,canvasHeight;

    // Pick whole framebuffer pixels per GUI unit, independent of the HUD scale.
    static int pixelScale(int pixelsWide,int pixelsHigh,int preferred) {
        int minimum=pixelsWide>=840 && pixelsHigh>=480 ? 2 : 1;
        int fit=Math.max(minimum,Math.min(pixelsWide/480,pixelsHigh/300));
        int readable=Math.max(2,Math.min(pixelsWide/800,pixelsHigh/450));
        int scale=Math.min(fit,Math.max(preferred,readable));
        // Unifont uses half-unit pixels. An odd scale gives Chinese strokes uneven widths.
        // Keep an even GUI preference when the compact layout can accommodate it.
        if (preferred>=4 && preferred%2==0 && scale%2!=0 && scale>1) {
            int compactFit=Math.min(pixelsWide/420,pixelsHigh/240);
            return scale<preferred && compactFit>=scale+1 ? scale+1 : scale-1;
        }
        return scale;
    }

    @Override protected void init() {
        finishDrag(false);
        finishTimeEdit(false);
        lanes.clear();
        controls.clear();
        sliding=null;
        rails.clear();
        badgeView=null;
        var window=minecraft.getWindow();
        int pixels=pixelScale(window.getWidth(),window.getHeight(),(int)window.getGuiScale());
        uiScale=(float)(pixels/window.getGuiScale());
        canvasWidth=Math.ceilDiv(window.getWidth(),pixels);
        canvasHeight=Math.ceilDiv(window.getHeight(),pixels);
        hits.clear();
        left=Math.clamp(canvasWidth/5,canvasWidth>=420?110:89,160);
        right=canvasWidth-Math.clamp(canvasWidth/4,canvasWidth>=420?162:136,196);
        top=26;
        layoutTimeline();
        clock=System.nanoTime();
        orbit=seeking=false;
        if (dialog!=null && dialog!=Dialog.RANK) {
            createInput(edit.getValue());
            if (dialog==Dialog.REPLACE) edit.setEditable(false);
        }
        reveal();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        finishDrag(false);
        finishTimeEdit(false);
        lanes.clear();
        controls.clear();
        endStudio(true);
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
            String msg=Objects.toString(ex.getMessage(),tr("editor.invalid"));
            if (dialog!=null) error=msg; else info(msg);
        }
    }
    private void changed() {
        camera.time=Math.min(camera.time,duration()-.01f);
        reveal();
    }
    private int treeLines() { return Math.max(1,(bottom-top-95)/16); }
    private void reveal() {
        treeScroll=Math.clamp(treeScroll,Math.max(0,session.index()-treeLines()+1),session.index());
    }
    private void select(int index) {
        page=Page.LAYERS;
        laneSelection=-1;
        session.select(index);
        propScroll=0;
        reveal();
        var row=session.row();
        if (camera.time<flight()+row.start() || camera.time>=flight()+row.start()+row.layer().life()+row.layer().trail())
            camera.time=flight()+row.start()+row.layer().life()*.52f;
        if (timeEdit==null && zoomSpan>0 && (camera.time<timelineOrigin || camera.time>timelineOrigin+span()))
            timelineOrigin=Math.clamp(camera.time-span()*.5,0,duration()-span());
    }

    private void panel(GuiGraphics g,int x,int y,int w,int h,int fill,boolean inset) {
        g.fill(x,y,x+w,y+h,0xff121212);
        g.fill(x+1,y+1,x+w-1,y+h-1,inset?0xff444444:WHITE);
        g.fill(x+2,y+2,x+w-1,y+h-1,inset?WHITE:0xff535353);
        g.fill(x+2,y+2,x+w-2,y+h-2,fill);
    }
    private void text(GuiGraphics g,String s,int x,int y,int limit,int color) {
        String clipped=font.plainSubstrByWidth(s,Math.max(0,limit));
        if (clipped.length()<s.length() && mx>=x && mx<x+limit && my>=y && my<y+10) hoverText=s;
        g.drawString(font,clipped,x,y,color,false);
    }
    private void center(GuiGraphics g,String s,int x,int y,int w,int color) {
        String t=font.plainSubstrByWidth(s,Math.max(0,w-2));
        if (t.length()<s.length() && mx>=x && mx<x+w && my>=y && my<y+10) hoverText=s;
        g.drawString(font,t,x+(w-font.width(t))/2,y,color,true);
    }
    private void hit(int x,int y,int w,int h,Runnable action) {
        hits.add(new Hit(x,y,w,h,action));
    }
    private static final String[] ROMAN={"","I","II","III","IV"};

    private String rankHint(int missing) {
        var view=GameplayView.client;
        int target=Research.minimumRank(missing);
        return tr("editor.rank_needed",RankRules.label(target),view.ranks().threshold(target)-view.completed());
    }

    private void goalHover(int feature,int x,int y,int w,int h) {
        if (dialog!=null || mx<x || mx>=x+w || my<y || my>=y+h || minecraft.player.isCreative()) return;
        int missing=feature & ~GameplayView.client.unlocked();
        if (missing!=0) hoverText=rankHint(missing);
    }

    private void openRanks() {
        playing=orbit=seeking=false;
        dialog=Dialog.RANK;
        label=tr("editor.rank_title");
        hits.clear();
    }

    private void drawRanks(GuiGraphics g,int x,int y,int w,int h) {
        var view=GameplayView.client;
        int rank=view.rank(), count=view.completed(), missing=missingResearch();
        int target=Research.minimumRank(missing);
        String status=rank==4 ? tr("editor.rank_max",count)
            : tr("editor.rank_progress",count,view.ranks().threshold(rank+1));
        text(g,status,x+100,y+8,w-110,INK);
        text(g,missing!=0 ? rankHint(missing) : tr("editor.rank_ready"),x+10,y+25,w-20,
            missing!=0 ? 0xff842020 : 0xff20502d);
        for (int i=1;i<=4;i++) {
            int row=y+42+(i-1)*35;
            int accent=i==rank?GOLD:i==target && missing!=0?0xffff9561:i<rank?0xff89ce9c:0xff999999;
            g.fill(x+9,row,x+w-9,row+33,i==rank?0xff364568:0xff34363d);
            g.fill(x+9,row,x+12,row+33,accent);
            String title=ROMAN[i]+"  "+RankRules.label(i).getString();
            if (i==rank) title+="  "+tr("editor.current_rank");
            text(g,title,x+17,row+5,w-135,accent);
            text(g,tr("editor.rank_at",view.ranks().threshold(i)),x+w-110,row+5,96,WHITE);
            text(g,Component.translatable("rank.skybloom."+i+".effects").getString(),x+17,row+19,w-34,WHITE);
        }
        int half=(w-24)/2;
        button(g,tr("editor.advancements"),x+10,y+h-27,half,18,()->{
            var connection=minecraft.getConnection();
            if (connection==null) return;
            var advancements=connection.getAdvancements();
            var root=advancements.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                com.tozyx.skybloom.SkyBloom.ID,"progression/root"));
            if (root!=null) advancements.setSelectedTab(root,false);
            minecraft.setScreen(new net.minecraft.client.gui.screens.advancements.AdvancementsScreen(advancements,this));
        });
        button(g,tr("editor.close"),x+14+half,y+h-27,half,18,this::dismiss);
    }

    private GameplayView badgeView;
    private String badgeText, badgeTip;
    private int badgeWidth;

    private void rankBadge(GuiGraphics g,int x,int w) {
        var view=GameplayView.client;
        int rank=view.rank();
        boolean hover=mx>=x && mx<x+w && my>=5 && my<21;
        g.fill(x,5,x+w,21,hover?0xff495c89:0xff343d52);
        if (view!=badgeView || w!=badgeWidth) {
            badgeView=view;
            badgeWidth=w;
            String name=RankRules.label(rank).getString();
            String progress=rank==4?"":"  "+view.completed()+"/"+view.ranks().threshold(rank+1);
            badgeText=ROMAN[rank]+" "+name+progress;
            if (font.width(badgeText)>w-4) badgeText=ROMAN[rank]+progress;
            if (font.width(badgeText)>w-4) badgeText=ROMAN[rank];
            badgeTip=name+progress+"  "+tr("editor.rank_title");
        }
        center(g,badgeText,x,8,w,GOLD);
        if (rank<4) g.fill(x,19,x+w*view.completed()/view.ranks().threshold(rank+1),21,GOLD);
        hit(x,5,w,16,this::openRanks);
        if (hover) hoverText=badgeTip;
    }

    private ShellDesign checkedDesign;
    private int required;
    private GameplayView quotedRules;
    private boolean quotedCreative;

    private int missingResearch() {
        if (minecraft.player.isCreative() || GameplayView.client.unlocked()==Research.ALL) return 0;
        if (checkedDesign!=session.design()) {
            checkedDesign=session.design();
            required=Research.required(checkedDesign);
        }
        return required & ~GameplayView.client.unlocked();
    }

    private String restricted(int feature) {
        return !minecraft.player.isCreative() && (feature & ~GameplayView.client.unlocked())!=0 ? "§6[×] §r" : "";
    }

    private boolean quoteChanged() {
        var view=GameplayView.client;
        return quotedRules.price()!=view.price() || quotedRules.table()!=view.table()
            || quotedCreative!=minecraft.player.isCreative() || missingResearch()!=0;
    }

    private void craft() {
        if (requiresTable()) {
            info(Component.translatable("message.skybloom.table").getString());
            return;
        }
        if (missingResearch()!=0) { openRanks(); return; }
        quotedRules=GameplayView.client;
        quotedCreative=minecraft.player.isCreative();
        costPage = 0;
        craftCasing=session.design().casing();
        if (!quotedCreative && quotedRules.price()>0) {
            if (session.rows().stream().allMatch(row -> row.layer().hidden()))
                throw new IllegalArgumentException(tr("editor.hidden_all"));
            cost = new ShellCost(session.design(),quotedRules.price());
        } else cost = null;
        ask(Dialog.CRAFT,tr("editor.batch"),Integer.toString(ShellCost.BATCH_SIZE),raw->{
            if (quoteChanged()) throw new IllegalArgumentException(tr("editor.rules_changed"));
            int quantity;
            try { quantity=Integer.parseInt(raw); }
            catch (NumberFormatException invalid) { throw new IllegalArgumentException(tr("editor.integer")); }
            if (!ShellCost.validQuantity(quantity)) throw new IllegalArgumentException(tr("editor.range"));
            if (cost != null) {
                for (var entry : cost.required(quantity).entrySet()) {
                    int missing = entry.getValue() - ShellCost.available(minecraft.player.getInventory(),entry.getKey());
                    if (missing > 0) throw new IllegalArgumentException(Component.translatable(
                        "message.skybloom.missing",entry.getKey().getDescription(),missing).getString());
                }
            }
            String data=ShellData.of(session.design().withCasing(craftCasing)).json();
            CustomShell.send.accept(new CustomShell.Craft(data,quantity));
            session.casing(craftCasing);
            info(tr("editor.request",quantity));
        });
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
    // Each row is a bit mask. Icons stay pixel-aligned at every GUI scale.
    private static final int[] EYE={0x000,0x0f8,0x104,0x272,0x471,0x272,0x104,0x0f8,0x000};
    private static final int[] EYE_OFF={0x002,0x004,0x008,0x411,0x222,0x144,0x0f8,0x100,0x200};
    private static final int[] PENCIL={0x300,0x380,0x140,0x0a0,0x050,0x028,0x014,0x00c,0x004};

    private void icon(GuiGraphics g,int[] rows,int x,int y,int normal,int hover,Runnable action) {
        var area=new Hit(x,y,16,16,action);
        hits.add(area);
        int color=area.contains(mx,my)?hover:normal;
        for (int row=0;row<rows.length;row++) {
            for (int bits=rows[row];bits!=0;bits&=bits-1) {
                int px=x+2+Integer.numberOfTrailingZeros(bits);
                g.fill(px,y+3+row,px+1,y+4+row,color);
            }
        }
    }

    private void header(GuiGraphics g) {
        panel(g,2,2,canvasWidth-4,22,PAPER,false);
        int x=canvasWidth-7;
        String[] names={tr("editor.close"),tr("editor.test"),tr("editor.craft"),tr("editor.export"),tr("editor.import"),tr("editor.redo"),tr("editor.undo"),tr("editor.new")};
        Runnable[] acts={this::onClose,()->{ Preview.launchDesign(session.design()); onClose(); },
            this::craft,this::exportFile,this::importFile,session.canRedo()?()->{session.redo();changed();}:null,
            session.canUndo()?()->{session.undo();changed();}:null,()->load(DesignSession.blank(tr("editor.untitled")))};
        int bw=Math.clamp((canvasWidth-98)/8,25,47);
        for (int i=0;i<names.length;i++) {
            x-=bw;
            if (i==2 && missingResearch()!=0) {
                button(g,tr("editor.locked"),x,5,bw,16,acts[i]);
                if (mx>=x && mx<x+bw && my>=5 && my<21) hoverText=rankHint(missingResearch());
            } else button(g,names[i],x,5,bw,16,acts[i]);
            x-=2;
        }
        if (GameplayView.client.gated() && !minecraft.player.isCreative() && x>=65) {
            int badgeWidth=Math.min(136,Math.max(21,x-65));
            rankBadge(g,x-badgeWidth,badgeWidth);
            x-=badgeWidth+3;
        }
        String title=(session.design().equals(saved)?"":"* ")+session.design().name();
        String visible=font.plainSubstrByWidth(title,Math.max(0,x-28));
        int pen=10+font.width(visible);
        text(g,title,8,9,x-28,INK);
        hit(5,5,pen-5,16,this::rename);
        icon(g,PENCIL,pen,5,INK,0xff493180,this::rename);
    }

    private void rename() {
        ask(Dialog.NAME,tr("editor.name"),session.design().name(),s->session.metadata(s,session.design().seed()));
    }

    private void copyLayer() {
        copiedLayer=session.row().layer();
        info(tr("editor.copied"));
    }

    private void pasteLayer() {
        if (copiedLayer==null) { info(tr("editor.copy_first")); return; }
        session.insertLayer(copiedLayer);
        select(session.index());
        changed();
        info(tr("editor.pasted"));
    }

    private void tree(GuiGraphics g) {
        panel(g,2,top,left-3,bottom-top-2,PAPER,false);
        int halfHeader=(left-13)/2;
        button(g,tr("editor.copy"),6,top+1,halfHeader,15,this::copyLayer);
        button(g,tr("editor.paste"),8+halfHeader,top+1,halfHeader,15,copiedLayer==null?null:this::pasteLayer);
        button(g,tr("editor.templates"),6,top+18,halfHeader,15,()->browse(Kind.LAYER));
        button(g,tr("editor.save_template"),8+halfHeader,top+18,halfHeader,15,()->savePreset(Kind.LAYER));
        int w=left-13, y=top+36, h=treeLines()*16;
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
            text(g,(n+1)+" "+tr(SHAPES[l.shape().ordinal()])+(l.star()==ShellDesign.Star.plain?"":" "+tr(STARS[l.star().ordinal()])),px+11,py+4,left-px-34,l.hidden()?0xff999999:chosen?GOLD:WHITE);
            hit(8,py,w-17,16,()->select(index));
            icon(g,l.hidden()?EYE_OFF:EYE,left-26,py,l.hidden()?0xff989898:WHITE,GOLD,()->{
                session.toggleHidden(index);
                info(l.hidden()?tr("editor.shown"):tr("editor.hidden"));
            });
        }
        scrollMark(g,left-9,y,h,treeScroll,session.rows().size(),treeLines(),v->treeScroll=v);
        String[] labels={"+","-",tr("editor.child"),tr("editor.clone"),tr("editor.up"),tr("editor.down")};
        DesignSession.Action[] actions={ADD,DELETE,CHILD,COPY,UP,DOWN};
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
    private record ScrollRail(int x,int y,int height,int thumb,int size,int range,
                              java.util.function.IntConsumer move) {
        boolean contains(double a,double b) { return a>=x-2 && a<x+4 && b>=y && b<y+height; }
    }
    private final List<ScrollRail> rails=new ArrayList<>();
    private ScrollRail sliding;
    private double thumbGrab;

    private void slide(double y) {
        double fraction=(y-sliding.y-thumbGrab)/(sliding.height-sliding.size);
        sliding.move.accept((int)Math.round(Math.clamp(fraction,0,1)*sliding.range));
    }

    private void scrollMark(GuiGraphics g,int x,int y,int h,int offset,int total,int shown,
                            java.util.function.IntConsumer move) {
        if (total<=shown) return;
        int size=Math.max(6,h*shown/total);
        int pos=y+(h-size)*offset/(total-shown);
        var rail=new ScrollRail(x,y,h,pos,size,total-shown,move);
        rails.add(rail);
        g.fill(x-1,y,x+3,y+h,0xff333333);
        g.fill(x-1,pos,x+3,pos+size,rail.contains(mx,my) || (sliding!=null && sliding.y==y)?GOLD:WHITE);
        g.fill(x,pos+1,x+2,pos+size-1,0xff999999);
    }
    private int rgb(String color) { return 0xff000000 | Integer.parseInt(color.substring(1),16); }

    private void group(List<Field> rows,Section section,Field... controls) {
        rows.add(new Field(tr(section.label),null,section.ordinal(),""));
        if (!folded.contains(section)) Collections.addAll(rows,controls);
    }

    private List<Field> fields() {
        var l=session.row().layer();
        var list=new ArrayList<Field>();
        var fx=l.effects();
        if (l.shape()==ShellDesign.Shape.nebula) group(list,Section.NEBULA,
            new Field(tr("editor.ac.density"),"accents.density",fx.density(),".1"),
            new Field(tr("editor.ac.hollow"),"accents.hollow",fx.hollow(),".05"),
            new Field(tr("editor.ac.noise"),"accents.noise",fx.noise(),".01"),
            new Field(tr("editor.ac.lifeScatter"),"accents.lifeScatter",fx.lifeScatter(),".02"));
        Field special=switch (l.star()) {
            case plain -> null;
            case willow -> new Field(tr("editor.embers"),"embers",l.embers(),"5");
            case twinkle -> fx.flicker()!=ShellDesign.Flicker.off?null:new Field(tr("editor.rate"),"twinkleRate",l.twinkleRate(),".1");
            case bees -> new Field(tr("editor.bee_range"),"beeRange",l.beeRange(),".1");
            case colorShift -> new Field(tr("editor.blend"),"blendTime",l.blendTime(),".05");
            case crackle -> new Field(tr("editor.crackle_range"),"crackleRange",l.crackleRange(),".1");
        };
        if (special!=null) group(list,Section.STAR,special);
        group(list,Section.BASIC,new Field(tr("editor.count"),"count",l.count(),"1"),
            new Field(tr("editor.size"),"size",l.size(),".02"),new Field(tr("editor.delay"),"delay",l.delay(),"1"),
            new Field(tr("editor.life"),"life",l.life(),"1"),new Field(tr("editor.seed"),"seed",session.design().seed(),"1"));
        group(list,Section.MOTION,new Field(tr("editor.speed"),"speed",l.speed(),".05"),
            new Field(tr("editor.gravity"),"gravity",l.gravity(),".001"),new Field(tr("editor.drag"),"drag",l.drag(),".005"),
            new Field(tr("editor.tilt"),"tilt",l.tilt(),"5"),new Field(tr("editor.roll"),"roll",l.roll(),"5"),
            new Field(tr("editor.jitter"),"jitter",l.jitter(),".01"));
        group(list,Section.LIGHT,new Field(tr("editor.intensity"),"glowIntensity",l.glowIntensity(),".1"),
            new Field(tr("editor.trail"),"trail",l.trail(),"1"),new Field(tr("editor.brightness"),"trailBrightness",l.trailBrightness(),".1"),
            new Field(tr("editor.decay"),"afterglowDecay",l.afterglowDecay(),".1"));
        if (l.child()!=null) group(list,Section.SPLIT,new Field(tr("editor.split"),"at",l.child().at(),"1"),
            new Field(tr("editor.every"),"every",l.child().every(),"1"),new Field(tr("editor.angle"),"spinStep",l.child().spinStep(),"5"));
        group(list,Section.ACCENTS,
            new Field(tr("editor.ac.flicker"),"flicker",fx.flicker().ordinal(),"toggle"),
            new Field(tr("editor.ac.mixed"),"mixed",fx.mixed()?1:0,"toggle"),
            new Field(tr("editor.ac.shed"),"shed",fx.shed()?1:0,"toggle"));
        if (fx.flicker()!=ShellDesign.Flicker.off) group(list,Section.FLICKER,
            new Field(tr("editor.ac.flickerStart"),"accents.flickerStart",fx.flickerStart(),".05"),
            new Field(tr("editor.ac.frequency"),"accents.frequency",fx.frequency(),".5"),
            new Field(tr("editor.ac.depth"),"accents.depth",fx.depth(),".05"),
            new Field(tr("editor.ac.coverage"),"accents.coverage",fx.coverage(),".05"),
            new Field(tr("editor.ac.phase"),"accents.phase",fx.phase(),".05"));
        if (fx.mixed()) group(list,Section.MIXED,
            new Field(tr("editor.ac.spacing"),"accents.spacing",fx.spacing(),".05"),
            new Field(tr("editor.ac.grainSize"),"accents.grainSize",fx.grainSize(),".05"),
            new Field(tr("editor.ac.grainLight"),"accents.grainLight",fx.grainLight(),".1"));
        if (fx.shed()) group(list,Section.SHED,
            new Field(tr("editor.ac.interval"),"accents.interval",fx.interval(),"1"),
            new Field(tr("editor.ac.shedLife"),"accents.shedLife",fx.shedLife(),"1"),
            new Field(tr("editor.ac.inherit"),"accents.inherit",fx.inherit(),".02"),
            new Field(tr("editor.ac.scatter"),"accents.scatter",fx.scatter(),".01"),
            new Field(tr("editor.ac.fall"),"accents.fall",fx.fall(),".001"),
            new Field(tr("editor.ac.shedSize"),"accents.shedSize",fx.shedSize(),".02"),
            new Field(tr("editor.ac.shedLight"),"accents.shedLight",fx.shedLight(),".1"));
        return list;
    }
    private void accent(String key,com.google.gson.JsonPrimitive value) {
        session.change(o->{
            if (!o.has("accents")) o.add("accents",new com.google.gson.JsonObject());
            o.getAsJsonObject("accents").add(key,value);
        });
        changed();
    }

    private void accentButton(GuiGraphics g,int x,int y,int w,Field field) {
        boolean flicker=field.key.equals("flicker");
        var choices=ShellDesign.Flicker.values();
        int current=field.value.intValue();
        String mode=flicker?choices[current].name():current==0?"off":"on";
        String prefix=flicker?restricted(Research.TWINKLE.bit()):"";
        button(g,prefix+field.label+"  "+tr("editor.ac."+mode)+" >",x,y,w,15,()->{
            if (flicker) accent(field.key,new com.google.gson.JsonPrimitive(choices[(current+1)%choices.length].name()));
            else accent(field.key,new com.google.gson.JsonPrimitive(current==0));
            folded.remove(Section.valueOf(field.key.toUpperCase(Locale.ROOT)));
        });
        if (mx>=x && mx<x+w && my>=y && my<y+15) hoverText=tr("editor.ac.tip_"+field.key);
        if (flicker) goalHover(Research.TWINKLE.bit(),x,y,w,15);
    }

    private void value(Field f,String raw) {
        BigDecimal number=new BigDecimal(raw.trim());
        var flash=session.design().flash();
        if (f.key.startsWith("accents.")) {
            accent(f.key.substring(8),new com.google.gson.JsonPrimitive(number));
            return;
        }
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

    private record Control(Field field,int x,int y,int labelWidth,int width,boolean angle) {
        boolean label(double a,double b) { return a>=x && a<x+labelWidth && b>=y && b<y+15; }
        boolean number(double a,double b) { return a>=x+labelWidth+14 && a<x+width-14 && b>=y && b<y+15; }
        boolean icon(double a) { return angle && a>=x+labelWidth-14; }
    }
    private final List<Control> controls=new ArrayList<>();
    private Field dragging, tip, dial;
    private int dialX,dialY;
    private double startX, pointerX, pointerY, sampledX, dialDegrees;
    private BigDecimal dragValue;
    private boolean moved, editOnClick;
    private String lastInput, hoverKey;
    private long hoverStart;

    private static String decimal(Number n) {
        return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
    }

    private void numeric(GuiGraphics g,int x,int y,int w,Field f) {
        int lw=Math.clamp(w-82,44,70);
        boolean angle=f.angle();
        var c=new Control(f,x,y,lw,w,angle);
        controls.add(c);
        boolean active=dragging!=null && dragging.key.equals(f.key);
        boolean hover=c.label(mx,my) || c.number(mx,my);
        if (hover) tip=f;
        if (active || hover) g.fill(x,y,x+lw-1,y+15,active?0xff566793:0xffa5b4d0);
        text(g,f.label,x,y+3,lw-(angle?15:1),active?WHITE:INK);
        if (angle) {
            int cx=x+lw-8;
            panel(g,cx-6,y+1,13,13,0xff34363c,true);
            dialFace(g,cx,y+7,4,f.value.doubleValue());
        }
        button(g,"-",x+lw,y,13,15,()->step(f,-1));
        button(g,"+",x+w-13,y,13,15,()->step(f,1));
        panel(g,x+lw+14,y,w-lw-28,15,0xff252525,true);
        center(g,decimal(f.value),x+lw+16,y+4,w-lw-32,active?GOLD:WHITE);
    }

    private boolean clickControl(double x,double y,int key) {
        for (var c:controls) {
            boolean label=c.label(x,y);
            if (!label && !c.number(x,y)) continue;
            var f=c.field;
            if (key==1 && label) {
                guard(()->value(f,session.numericDefault(f.key)));
            } else if (key==0 && label && c.icon(x)) {
                dial=f;
                dialX=Math.clamp(right-53,51,canvasWidth-51);
                dialY=Math.clamp(c.y+7,65,canvasHeight-65);
            } else if (key==0) beginDrag(f,x,y,!label);
            else return false;
            return true;
        }
        return false;
    }

    private void beginDrag(Field f,double x,double y,boolean click) {
        dragging=f;
        startX=pointerX=sampledX=x;
        dragValue=new BigDecimal(f.value.toString());
        dialDegrees=f.value.doubleValue();
        pointerY=y;
        lastInput=decimal(f.value);
        editOnClick=click;
        moved=dial!=null;
        session.beginGesture();
    }

    // Sample at frame rate, not at the mouse polling rate. Each accepted change rebuilds the preview.
    private void updateDrag() {
        if (dragging==null || !moved) return;
        String raw;
        if (dial!=null) {
            double dx=pointerX-dialX,dy=pointerY-dialY;
            if (dx*dx+dy*dy<9) return;
            double degrees=Math.toDegrees(Math.atan2(dx,-dy));
            dialDegrees+=Math.IEEEremainder(degrees-dialDegrees,360);
            if (dialDegrees>360) dialDegrees-=360;
            if (dialDegrees< -360) dialDegrees+=360;
            int snap=hasShiftDown()?15:1;
            raw=Long.toString(Math.round(dialDegrees/snap)*snap);
        } else {
            int spacing=hasShiftDown()?6:3;
            long steps=(long)((pointerX-sampledX)/spacing);
            if (steps==0) return;
            sampledX+=steps*spacing;
            var increment=new BigDecimal(dragging.step);
            if (hasShiftDown() && increment.scale()>0) increment=increment.movePointLeft(1);
            if (hasControlDown()) increment=increment.movePointRight(1);
            var next=dragValue.add(increment.multiply(BigDecimal.valueOf(steps)));
            try {
                value(dragging,decimal(next));
                dragValue=next;
            } catch (IllegalArgumentException | ArithmeticException ex) {
                // Stay at the last valid value so reversing direction responds immediately.
                info(Objects.toString(ex.getMessage(),tr("editor.invalid")));
            }
            return;
        }
        if (raw.equals(lastInput)) return;
        lastInput=raw;
        guard(()->value(dragging,raw));
    }

    private void finishDrag(boolean cancel) {
        if (dragging!=null) {
            session.endGesture(cancel);
            dragging=null;
            changed();
        }
        dial=null;
    }

    private void dialFace(GuiGraphics g,int x,int y,int radius,double degrees) {
        int ticks=radius>5?24:8;
        for (int i=0;i<ticks;i++) {
            double a=Math.TAU*i/ticks;
            int px=x+(int)Math.round(Math.sin(a)*radius),py=y-(int)Math.round(Math.cos(a)*radius);
            int size=radius>5 && i%6==0?2:1;
            g.fill(px,py,px+size,py+size,size==2?WHITE:0xffa0a0a0);
        }
        double a=Math.toRadians(degrees);
        for (int i=0;i<radius;i++) {
            int px=x+(int)Math.round(Math.sin(a)*i),py=y-(int)Math.round(Math.cos(a)*i);
            g.fill(px,py,px+2,py+2,GOLD);
        }
    }

    private void parameterOverlay(GuiGraphics g,long now) {
        if (dial!=null) {
            hoverKey=null;
            int x=dialX,y=dialY;
            panel(g,x-49,y-62,98,124,PAPER,false);
            panel(g,x-44,y-43,88,86,0xff24252a,true);
            var l=session.row().layer();
            float angle=switch(dial.key) {
                case "tilt" -> l.tilt();
                case "roll" -> l.roll();
                default -> l.child().spinStep();
            };
            dialFace(g,x,y,36,angle);
            center(g,dial.label+" "+decimal(angle)+"°",x-45,y-56,90,INK);
            center(g,"Shift  15°",x-45,y+47,90,INK);
            return;
        }
        String key=tip==null?null:tip.key;
        if (!Objects.equals(hoverKey,key)) { hoverKey=key; hoverStart=now; }
        if (tip==null || dragging!=null || now-hoverStart<350_000_000L) return;
        String suffix=key.startsWith("launchSmoke.") || key.startsWith("burstSmoke.")
            ? "smoke."+key.substring(key.indexOf('.')+1) : key;
        int w=Math.min(198,canvasWidth-12);
        var lines=font.split(Component.literal(tr("editor.help."+suffix)),w-10);
        var hints=font.split(Component.literal(tr("editor.help.controls",decimal(new BigDecimal(session.numericDefault(key))))
            +(tip.angle()?" "+tr("editor.help.dial"):"")),w-10);
        int h=23+10*(lines.size()+hints.size()),x=Math.max(3,right-w-5),y=Math.clamp(my-12,3,Math.max(3,canvasHeight-h-3));
        g.fill(x,y,x+w,y+h,0xfa100010);
        g.renderOutline(x+1,y+1,w-2,h-2,0xff57328b);
        g.drawString(font,tip.label,x+5,y+5,GOLD,false);
        int lineY=y+17;
        for (var line:lines) { g.drawString(font,line,x+5,lineY,WHITE,false); lineY+=10; }
        for (var line:hints) { g.drawString(font,line,x+5,lineY+2,0xffaaaaff,false); lineY+=10; }
    }
    private void flashProperties(GuiGraphics g,int x,int w) {
        var d=session.design();
        var f=d.flash();
        String hex=String.format(Locale.ROOT,"#%06X",d.flashRgb());
        if (!heading(g,x,top+18,w,Section.FLASH)) return;
        int y=top+36;
        Runnable pick=()->ask(Dialog.COLOR,tr("editor.flash_color"),hex,raw->{
            String color=raw.startsWith("#")?raw:"#"+raw;
            session.flash(new ShellDesign.Flash(color,f.brightness(),f.duration()));
        });
        button(g,f.color().equals("auto")?tr("editor.pick_auto"):hex,x+19,y,w-19,16,pick);
        panel(g,x,y,17,16,0xff000000|d.flashRgb(),true);
        hit(x,y,17,16,pick);
        numeric(g,x,top+56,w,new Field(tr("editor.flash_light"),"brightness",f.brightness(),".1"));
        numeric(g,x,top+73,w,new Field(tr("editor.duration"),"duration",f.duration(),"1"));
        text(g,tr("editor.lasts",new BigDecimal(f.duration()).divide(BigDecimal.valueOf(20)).toPlainString()),x,top+93,w,INK);
        button(g,tr("editor.pick_auto"),x,top+106,w,15,f.color().equals("auto")?null:
            ()->session.flash(new ShellDesign.Flash("auto",f.brightness(),f.duration())));
        if (bottom-top>=144) button(g,tr("editor.replay_flash"),x,top+124,w,16,()->{
            camera.time=flight(); playing=true; clock=System.nanoTime();
        });
    }

    private void tab(GuiGraphics g,String text,int x,int w,boolean selected,Runnable action) {
        tab(g,text,x,w,top+2,selected,action);
    }

    private void tab(GuiGraphics g,String text,int x,int w,int y,boolean selected,Runnable action) {
        if (selected) {
            panel(g,x,y,w,15,0xff515e80,true);
            center(g,text,x,y+3,w,GOLD);
        } else button(g,text,x,y,w,15,action);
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
        Runnable pick=()->ask(Dialog.COLOR,tr("editor.color"),hex,raw->{
            String color=raw.startsWith("#")?raw:"#"+raw;
            session.changeSection(key,o->o.addProperty(field,color));
            focusPage();
        });
        panel(g,x,y,17,15,rgb(hex),true);
        hit(x,y,17,15,pick);
        button(g,auto?tr("editor.auto"):hex,x+18,y,w-55,15,pick);
        button(g,tr("editor.reset"),x+w-36,y,36,15,auto?null:()->{
            session.changeSection(key,o->o.addProperty(field,"auto"));
            focusPage();
        });
    }

    private boolean heading(GuiGraphics g,int x,int y,int w,Section section) {
        boolean closed=folded.contains(section);
        panel(g,x,y,w,15,closed?0xff535e70:0xff424e69,false);
        text(g,(closed?"+  ":"−  ")+tr(section.label),x+5,y+4,w-9,closed?WHITE:GOLD);
        hit(x,y,w,15,()->{
            if (closed) folded.remove(section); else folded.add(section);
        });
        return !closed;
    }

    private void launchProperties(GuiGraphics g,int x,int w) {
        var l=session.design().launch();
        button(g,restricted(Research.path(l.path()))+tr("editor.path")+new String[]{tr("editor.straight"),tr("editor.spiral"),tr("editor.double"),tr("editor.sway")}[l.path().ordinal()]+"  >",x,top+18,w,15,()->{
            var paths=ShellDesign.Path.values();
            session.changeSection("launch",o->o.addProperty("path",paths[(l.path().ordinal()+1)%paths.length].name()));
            focusPage();
        });
        goalHover(Research.path(l.path()),x,top+18,w,15);
        int y=top+34;
        if (heading(g,x,y,w,Section.FLIGHT)) {
            numeric(g,x,y+16,w,new Field(tr("editor.height"),"launch.height",l.height(),"1"));
            numeric(g,x,y+32,w,new Field(tr("editor.average"),"launch.speed",l.speed(),"1"));
            y+=32;
            if (l.path()!=ShellDesign.Path.straight) {
                numeric(g,x,y+16,w,new Field(tr("editor.radius"),"launch.radius",l.radius(),".5"));
                numeric(g,x,y+32,w,new Field(tr("editor.turns"),"launch.turns",l.turns(),".25"));
                y+=32;
            }
        }
        y+=16;
        if (heading(g,x,y,w,Section.LIFT_LIGHT)) {
            colorControl(g,x,y+16,w,"launch","trailColor",l.trailColor(),"#FFDB68");
            numeric(g,x,y+32,w,new Field(tr("editor.brightness"),"launch.trailBrightness",l.trailBrightness(),".1"));
            y+=32;
        }
        if (bottom-y>=34) button(g,tr("editor.replay_launch",flight()),x,y+16,w,15,()->{
            camera.time=0;playing=true;clock=System.nanoTime();
        });
    }

    private void smokeProperties(GuiGraphics g,int x,int w) {
        tabSmoke(g,x,w/2-1,false);
        tabSmoke(g,x+w/2,w-w/2,true);
        var m=burstSmoke?session.design().burstSmoke():session.design().launchSmoke();
        String key=burstSmoke?"burstSmoke":"launchSmoke";
        colorControl(g,x,top+35,w,key,"color",m.color(),"#777783");
        var fields=new ArrayList<Field>();
        group(fields,Section.SMOKE,new Field(tr("editor.smoke_count"),key+".count",m.count(),"1"),
            new Field(tr("editor.smoke_size"),key+".size",m.size(),".1"),
            new Field(tr("editor.opacity"),key+".opacity",m.opacity(),".01"),
            new Field(tr("editor.lifetime"),key+".lifetime",m.lifetime(),"5"));
        group(fields,Section.DRIFT,new Field(tr("editor.spread"),key+".spread",m.spread(),".1"),
            new Field(tr("editor.rise"),key+".rise",m.rise(),".01"),
            new Field(tr("editor.drift"),key+".drift",m.drift(),".01"));
        drawFields(g,x,top+51,w,fields);
    }

    private void tabSmoke(GuiGraphics g,int x,int w,boolean after) {
        String label=after?tr("editor.after"):tr("editor.before");
        if (burstSmoke==after) {
            panel(g,x,top+18,w,15,0xff515e80,true);
            center(g,label,x,top+21,w,GOLD);
        } else button(g,label,x,top+18,w,15,()->{burstSmoke=after;propScroll=0;focusPage();});
    }

    private static final ShellDesign.Casing[] CASINGS = ShellDesign.Casing.values();
    private final ItemStack[] casingIcons = new ItemStack[CASINGS.length];
    private List<ShellDesign.Layer> bandLayers;
    private int bandColor = -1;

    private int casingWidth(int w) { return Math.min(180,w/2); }

    private void appearance(GuiGraphics g,int x,int y,int w) {
        text(g,tr("editor.appearance")+"  "+tr("editor.casing_"+craftCasing.name()),x,y-13,w,INK);
        var design=session.design();
        if (bandLayers!=design.layers()) {
            int rgb=FlameColor.bandRgb(design);
            if (rgb!=bandColor) {
                bandColor=rgb;
                for (int i=0;i<CASINGS.length;i++) casingIcons[i]=CustomShell.icon(CASINGS[i],rgb);
            }
            bandLayers=design.layers();
        }
        for (int i=0;i<CASINGS.length;i++) {
            var style=CASINGS[i];
            int a=x+i*w/CASINGS.length, b=x+(i+1)*w/CASINGS.length-1;
            boolean selected=style==craftCasing;
            boolean hover=mx>=a && mx<b && my>=y && my<y+20;
            g.fill(a,y,b,y+20,selected?GOLD:hover?WHITE:0xff343434);
            g.fill(a+1,y+1,b-1,y+19,selected?0xff515e80:hover?0xff636778:0xff252630);
            if (hover) hoverText=tr("editor.casing_"+style.name());
            hit(a,y,b-a,20,()->craftCasing=style);
        }
        g.flush();
        for (int i=0;i<CASINGS.length;i++)
            g.renderItem(casingIcons[i],x+(2*i+1)*w/(2*CASINGS.length)-8,y+2);
        g.flush();
    }

    private void choice(GuiGraphics g,int x,int w,String title,String value,int lock,Runnable action) {
        int y=top+20;
        String prefix=restricted(lock);
        String full=prefix+title+value;
        button(g,font.width(full)+8<=w?full:prefix+value,x,y,w,16,action);
        if (mx>=x && mx<x+w && my>=y && my<y+16) hoverText=title+value;
        goalHover(lock,x,y,w,16);
    }

    private static final int[] BOOK={0x000,0x3df,0x251,0x251,0x251,0x251,0x251,0x3df,0x060};
    private static final int[] DISK={0x1ff,0x1a5,0x3a5,0x3ff,0x201,0x2fd,0x2fd,0x201,0x3ff};
    private void paletteAction(GuiGraphics g,int x,int y,int[] pixels,String hint,Runnable action) {
        boolean hovered=mx>=x && mx<x+16 && my>=y && my<y+16;
        panel(g,x,y,16,16,hovered?0xff677498:0xff777777,false);
        icon(g,pixels,x,y,WHITE,GOLD,action);
        if (hovered) hoverText=tr(hint);
    }

    private void properties(GuiGraphics g) {
        int x=right+6,w=canvasWidth-right-14;
        panel(g,right+1,top,canvasWidth-right-3,bottom-top-2,PAPER,false);
        String[] names={tr("editor.layers"),tr("editor.launch"),tr("editor.smoke"),tr("editor.flash")};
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
        int half=(w-2)/2;
        choice(g,x,half,tr("editor.shape"),tr(SHAPES[shape]),Research.shape(layer.shape()),()->{
            var next=ShellDesign.Shape.values()[(shape+1)%SHAPES.length];
            session.change(o->o.addProperty("shape",next.name()));
            if (next==ShellDesign.Shape.nebula) {
                folded.remove(Section.NEBULA);
                propScroll=0;
            }
            changed();
        });
        choice(g,x+half+2,w-half-2,tr("editor.star"),tr(STARS[layer.star().ordinal()]),Research.star(layer.star()),()->{
            var stars=ShellDesign.Star.values();
            session.change(o->o.addProperty("star",stars[(layer.star().ordinal()+1)%stars.length].name()));
            folded.remove(Section.STAR);
            propScroll=0;
            changed();
        });
        int strip=w-76, y=top+39;
        panel(g,x,y,strip,16,0xff222222,true);
        paintRamp(g,x+2,y+2,strip-4,12,layer.colors(),layer.curves().gradient());
        hit(x,y,strip,16,()->openStudio("gradient"));
        if (mx>=x && mx<x+strip && my>=y && my<y+16) hoverText=tr("editor.fx.gradient");
        button(g,tr("editor.fx.curves"),x+strip+2,y,38,16,()->openStudio("size"));
        paletteAction(g,x+w-34,y,BOOK,"editor.palettes",()->browse(Kind.COLORS));
        paletteAction(g,x+w-16,y,DISK,"editor.save_colors",()->savePreset(Kind.COLORS));
        drawFields(g,x,top+59,w,fields());
    }

    private void drawFields(GuiGraphics g,int x,int start,int w,List<Field> fields) {
        int pitch=canvasHeight>=320?19:17;
        int rows=Math.max(1,(bottom-start-4)/pitch);
        maxProp=Math.max(0,fields.size()-rows);
        propScroll=Math.clamp(propScroll,0,maxProp);
        for (int i=0;i<rows && i+propScroll<fields.size();i++) {
            var f=fields.get(i+propScroll);
            int y=start+i*pitch;
            if (f.key==null) heading(g,x,y,w,Section.values()[f.value.intValue()]);
            else if (f.step.equals("toggle")) accentButton(g,x,y,w,f);
            else numeric(g,x,y,w,f);
        }
        scrollMark(g,canvasWidth-7,start,rows*pitch,propScroll,fields.size(),rows,v->propScroll=v);
    }

    private void viewport(GuiGraphics g) {
        int x=expandedTimeline?6:left+3,w=expandedTimeline?canvasWidth-12:right-left-6,y=top+2,h=bottom-top-6;
        if (dialog==Dialog.COLOR) {
            x=6;
            w=studioX()-12;
            y=7;
            h=canvasHeight-36;
        }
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
        // The renderer uses raw GUI coordinates for both GL viewport and scissor.
        g.pose().pushPose();
        g.pose().scale(1/uiScale,1/uiScale,1);
        try {
            int x0=Math.round(x*uiScale), y0=Math.round(y*uiScale);
            camera.render(g,session.preview(),x0,y0,Math.max(1,Math.round((x+w)*uiScale)-x0),
                Math.max(1,Math.round((y+h)*uiScale)-y0));
        } finally {
            g.pose().popPose();
        }
        text(g,tr("editor.zoom")+Math.round(camera.zoom*100)+"%",x+5,y+5,w-40,0xffb7c7e9);
        text(g,tr("editor.particles")+session.burst().reserved()+(w>=185?" / 131072":""),x+5,y+17,w-10,0xffb7c7e9);
        if (missingResearch()!=0)
            text(g,rankHint(missingResearch()),x+5,y+29,w-10,0xffffbe62);
        if (dialog!=Dialog.COLOR) button(g,tr("editor.home"),x+w-39,y+3,36,14,camera::reset);
        if (dialog==null && System.nanoTime()>=noticeUntil) center(g,w>162?tr("editor.drag_zoom"):tr("editor.rotate"),x,y+h-13,w,0xffb0bbd4);
    }

    private int duration() {
        return Math.max(flight()+session.burst().duration(),session.preview().tailEnd());
    }
    private enum Timing {
        DELAY("delay","delay"), LIFE("life","life"), TRAIL("trail","trail"), SPLIT("at","split");
        final String key, label;
        Timing(String key,String label) { this.key=key; this.label=label; }
        int read(ShellDesign.Layer l) {
            return switch(this) {
                case DELAY -> l.delay();
                case LIFE -> l.life();
                case TRAIL -> l.trail();
                case SPLIT -> l.child().at();
            };
        }
        int limit(int n,ShellDesign.Layer l) {
            return switch(this) {
                case DELAY -> Math.clamp(n,0,200);
                case LIFE -> Math.clamp(n,l.child()==null?2:Math.max(2,l.child().at()),200);
                case TRAIL -> Math.clamp(n,0,60);
                case SPLIT -> Math.clamp(n,1,l.life());
            };
        }
    }

    private record Lane(int index,int top,int height,int start,int life,int trail,int split) {
        Timing pick(double x,double y) {
            if (y<top || y>=top+height) return null;
            if (split>=0 && y<top+height/2 && Math.abs(x-split)<=4) return Timing.SPLIT;
            if (Math.abs(x-trail)<=3) return Timing.TRAIL;
            if (Math.abs(x-life)<=3 && (y>=top+height/2 || x>=life)) return Timing.LIFE;
            return x>=start-6 && x<=life ? Timing.DELAY : null;
        }
    }
    private record TimeEdit(Timing part,int initial,int anchor,double x,double origin,
                            double span,float previousTime,int first) {}
    private final List<Lane> lanes=new ArrayList<>();
    private TimeEdit timeEdit;
    private double timelineOrigin, zoomSpan, timeMouse;
    private boolean timeMoved;
    private int rejectedTick=-1;
    private int firstLane, laneSelection=-1;
    private boolean expandedTimeline;

    private void layoutTimeline() {
        int height=expandedTimeline?canvasHeight*54/100:Math.clamp(canvasHeight/5,54,88);
        bottom=canvasHeight-height;
        barLeft=Math.max(99,left+3);
        barRight=canvasWidth-20;
        barY=bottom+21;
        laneSelection=-1;
        lanes.clear();
    }

    private void toggleTimeline() {
        expandedTimeline=!expandedTimeline;
        layoutTimeline();
        controls.clear();
        hits.clear();
        if (!expandedTimeline) reveal();
    }

    private int visibleLanes() {
        return Math.min(session.rows().size(),Math.max(1,(canvasHeight-7-barY)/(expandedTimeline?16:13)));
    }

    private double span() {
        if (timeEdit!=null) return timeEdit.span;
        return zoomSpan==0 ? duration() : Math.min(duration(),zoomSpan);
    }
    private int at(float tick) {
        return barLeft+(int)Math.round((barRight-barLeft)*(tick-timelineOrigin)/span());
    }
    private int clipped(int x) { return Math.clamp(x,barLeft,barRight); }
    private void seek(double x) {
        playing=false;
        camera.time=(float)(timelineOrigin+Math.clamp((x-barLeft)/(barRight-barLeft),0,1)*span());
    }
    private void zoomTimeline(double x,double dy) {
        double fraction=Math.clamp((x-barLeft)/(barRight-barLeft),0,1);
        double focus=timelineOrigin+fraction*span();
        double next=Math.clamp(span()*Math.pow(1.35,-dy),Math.min(20,duration()),duration());
        zoomSpan=next>=duration()?0:next;
        timelineOrigin=Math.clamp(focus-fraction*next,0,duration()-next);
    }

    private boolean beginTimeEdit(double x,double y) {
        for (var lane:lanes) {
            Timing part=lane.pick(x,y);
            if (part==null || lane.index>=session.rows().size()) continue;
            var row=session.rows().get(lane.index);
            var l=row.layer();
            if (part==Timing.SPLIT && l.child()==null) return false;
            int anchor=flight()+row.start()+switch(part) {
                case DELAY -> 0;
                case LIFE -> l.life();
                case TRAIL -> l.life()+l.trail();
                case SPLIT -> l.child().at();
            };
            timeEdit=new TimeEdit(part,part.read(l),anchor,x,timelineOrigin,span(),camera.time,firstLane);
            timeMouse=x;
            rejectedTick=-1;
            timeMoved=playing=seeking=orbit=false;
            select(lane.index);
            session.beginGesture();
            return true;
        }
        return false;
    }

    // Freeze the scale while the design duration changes. Pan at the edges for longer edits.
    private void updateTimeEdit(long now) {
        var edit=timeEdit;
        if (edit==null) return;
        if (!timeMoved && Math.abs(timeMouse-edit.x)<1) return;
        timeMoved=true;
        var l=session.row().layer();
        Timing part=edit.part;
        double ticksPerUnit=edit.span/(barRight-barLeft);
        double advance=Math.clamp((now-clock)*1e-9,0,.05)*Math.max(20,edit.span*.35);
        if (timeMouse>=barRight && timeMouse>edit.x && rejectedTick<0 && part.read(l)<part.limit(1000,l))
            timelineOrigin+=advance;
        if (timeMouse<=barLeft && timeMouse<edit.x && part.read(l)>part.limit(0,l))
            timelineOrigin=Math.max(0,timelineOrigin-advance);
        int delta=(int)Math.round((timeMouse-edit.x)*ticksPerUnit+timelineOrigin-edit.origin);
        if (hasShiftDown()) {
            int nearest=delta;
            double best=4*ticksPerUnit;
            for (var row:session.rows()) {
                // Descendant markers move with their parent and cannot be stable snap targets.
                var path=session.row().path();
                if (row.path().size()>=path.size() && row.path().subList(0,path.size()).equals(path)) continue;
                int start=flight()+row.start();
                for (int t:new int[]{start,start+row.layer().life(),start+row.layer().life()+row.layer().trail()}) {
                    int distance=Math.abs(t-edit.anchor-delta);
                    if (distance<best) { nearest=t-edit.anchor; best=distance; }
                }
            }
            delta=nearest;
        }
        int next=part.limit(edit.initial+delta,l);
        if (next==rejectedTick) return;
        rejectedTick=-1;
        if (next==part.read(l)) return;
        rejectedTick=next;
        guard(()->{
            session.change(o->(part==Timing.SPLIT?o.getAsJsonObject("child"):o).addProperty(part.key,next));
            changed();
            rejectedTick=-1;
            float marker=edit.anchor+next-edit.initial;
            camera.time=Math.clamp(marker+(part==Timing.TRAIL || part==Timing.LIFE?-.5f:.5f),0f,duration()-.01f);
        });
    }

    private void finishTimeEdit(boolean cancel) {
        if (timeEdit==null) return;
        session.endGesture(cancel);
        if (cancel) {
            camera.time=timeEdit.previousTime;
            timelineOrigin=timeEdit.origin;
        }
        timeEdit=null;
        timelineOrigin=Math.clamp(timelineOrigin,0,duration()-span());
        changed();
    }

    private void toggle() {
        if (camera.time>=duration()) camera.time=0;
        playing=!playing;
        clock=System.nanoTime();
    }
    private void timeline(GuiGraphics g) {
        if (timeEdit==null) {
            timelineOrigin=Math.clamp(timelineOrigin,0,duration()-span());
            if (playing && (camera.time<timelineOrigin || camera.time>timelineOrigin+span()))
                timelineOrigin=Math.clamp(camera.time-span()*.2,0,duration()-span());
        }
        panel(g,2,bottom,canvasWidth-4,canvasHeight-bottom-2,PAPER,false);
        button(g,playing?"II":">",6,bottom+3,16,15,this::toggle);
        button(g,"|<",23,bottom+3,17,15,()->{camera.time=0;playing=false;timelineOrigin=zoomSpan=0;});
        center(g,Math.round(camera.time)+"t",41,bottom+7,barLeft-62,INK);
        button(g,expandedTimeline?"v":"^",barLeft-20,bottom+3,16,15,this::toggleTimeline);
        if (my>=bottom+3 && my<bottom+18 && mx>=6 && mx<barLeft-4) {
            if (mx<23) hoverText=tr(playing?"editor.pause":"editor.play");
            else if (mx<41) hoverText=tr("editor.home");
            else if (mx>=barLeft-20) hoverText=tr(expandedTimeline?"editor.timeline_close":"editor.timeline_expand");
        }
        int step=Math.max(1,(int)Math.ceil(span()*38/(barRight-barLeft)));
        if (step>5) step=10*Math.ceilDiv(step,10);
        panel(g,barLeft-2,barY-2,barRight-barLeft+4,canvasHeight-barY-3,0xff2e3039,true);
        for(int t=(int)Math.ceil(timelineOrigin/step)*step;t<=timelineOrigin+span();t+=step) {
            int pos=at(t);
            String stamp=(t/20f)+"s";
            if (pos+font.width(stamp)<=barRight) text(g,stamp,pos,bottom+5,barRight-pos,INK);
            g.fill(pos,barY,pos+1,canvasHeight-7,0xff555763);
        }
        int split=at(flight());
        var d=session.design();
        String trail=d.launch().trailColor();
        int color=trail.equals("auto")?GOLD:rgb(trail);
        if (split>barLeft) g.fill(barLeft,barY-5,clipped(split),barY-3,color);
        if (split>=barLeft && split<=barRight) g.fill(split,barY,split+1,canvasHeight-6,0xffc6c6c6);
        if(d.launchSmoke().duration()>0) {
            g.fill(barLeft,barY-3,clipped(at(flight()+d.launchSmoke().duration())),barY-1,0xff8792aa);
        }
        if(d.burstSmoke().duration()>0)
            g.fill(clipped(split),canvasHeight-6,clipped(at(flight()+d.burstSmoke().duration())),canvasHeight-4,0xff8792aa);
        if (page==Page.FLASH && d.flash().brightness()>0)
            g.fill(clipped(split),barY-3,clipped(at(flight()+d.flash().duration())),barY,0xff000000|d.flashRgb());

        int available=canvasHeight-7-barY;
        int count=visibleLanes();
        int pitch=Math.min(expandedTimeline?18:15,available/count);
        if (timeEdit!=null) firstLane=timeEdit.first;
        else if (laneSelection!=session.index()) {
            firstLane=Math.clamp(firstLane,Math.max(0,session.index()-count+1),session.index());
            laneSelection=session.index();
        }
        firstLane=Math.clamp(firstLane,0,session.rows().size()-count);
        panel(g,5,barY-2,barLeft-7,canvasHeight-barY-3,0xff303039,true);
        scrollMark(g,canvasWidth-6,barY,available,firstLane,session.rows().size(),count,v->firstLane=v);
        lanes.clear();
        for(int i=0;i<count;i++) {
            int index=firstLane+i;
            var row=session.rows().get(index);
            var l=row.layer();
            int start=flight()+row.start();
            int a=at(start), b=at(start+l.life()), c=at(start+l.life()+l.trail());
            int y=barY+i*pitch+1, h=pitch-2;
            int tint=l.hidden()?0xff777777:rgb(l.colors().get(l.colors().size()/2));
            boolean chosen=index==session.index();
            boolean over=my>=y-1 && my<y+h+1 && mx>=7 && mx<barRight;
            int band=chosen?0xff506080:over?0xff484b56:(index&1)==0?0xff333640:0xff262932;
            g.fill(7,y-1,barLeft-4,y+h,band);
            g.fill(barLeft,y-1,barRight,y+h,chosen?0x555574aa:over?0x25ffffff:(index&1)==0?0x12000000:0x26000000);
            g.fill(barLeft,y+h,barRight,y+h+1,0xff191b22);
            int indent=10+row.depth()*6;
            if (row.depth()>0) {
                g.fill(indent-4,y-1,indent-3,y+h/2+1,0xff999999);
                g.fill(indent-4,y+h/2,indent,y+h/2+1,0xff999999);
            }
            g.fill(indent,y+h/2-3,indent+6,y+h/2+3,tint);
            String name=(index+1)+"  "+tr(SHAPES[l.shape().ordinal()]);
            text(g,name,indent+9,y+(h-8)/2,barLeft-indent-14,l.hidden()?0xffaaaaaa:chosen?GOLD:WHITE);
            hit(7,y-1,barLeft-11,pitch,()->select(index));
            int emberEnd=at(start+l.life()+l.tailDuration());
            if (emberEnd<barLeft || a>barRight) continue;
            if (emberEnd>c) g.fill(clipped(c),y+1,clipped(emberEnd),y+3,0xffeea444);
            // A short or disabled tail still needs a distinct handle.
            int tail=Math.max(b+7,c);
            int fork=l.child()==null?-1:at(start+l.child().at());
            var lane=new Lane(index,y,h,a,b,tail,fork<barLeft || fork>barRight?-1:fork);
            lanes.add(lane);
            g.fill(clipped(a),y,clipped(c),y+h,0xff000000 | ((tint&0xfefefe)>>1));
            g.fill(clipped(a),y,clipped(b),y+h,tint);
            if (chosen) g.fill(clipped(a),y,clipped(b),y+1,WHITE);
            Timing hover=lane.pick(mx,my);
            if (hover!=null && timeEdit==null && dialog==null)
                hoverText=tr("editor.timeline_hint",index+1,tr("editor."+hover.label),hover.read(l));
            if (!chosen && !over) continue;
            if (a>=barLeft+5) g.fill(a-5,y+h/2,a,y+h,hover==Timing.DELAY?WHITE:tint);
            if (b>=barLeft && b<=barRight) {
                g.fill(b-2,y+h/2,b+3,y+h,0xff1b1b1b);
                g.fill(b-1,y+h/2,b+2,y+h-1,hover==Timing.LIFE?GOLD:WHITE);
            }
            if (tail>=barLeft && tail<=barRight+7) {
                int end=Math.min(tail,canvasWidth-2);
                g.fill(end-2,y+h/2,end+2,y+h,hover==Timing.TRAIL?WHITE:0xff61ddee);
            }
            if (fork>=barLeft && fork<=barRight) {
                g.fill(fork-3,y,fork+4,y+2,hover==Timing.SPLIT?WHITE:GOLD);
                g.fill(fork-1,y+2,fork+2,y+h/2,GOLD);
            }
        }
        int pos=at(camera.time);
        if (pos>=barLeft && pos<=barRight) {
            g.fill(pos,barY-4,pos+1,canvasHeight-6,WHITE);
            g.fill(pos-2,barY-4,pos+3,barY,GOLD);
        }
        if (timeEdit!=null) {
            var part=timeEdit.part;
            hoverText=tr("editor."+part.label)+"  "+part.read(session.row().layer())+" t";
        } else if (mx>=barLeft && mx<=barRight && my>=bottom+3 && my<barY)
            hoverText=tr("editor.timeline_ruler");
        hit(barLeft-2,bottom+3,barRight-barLeft+4,canvasHeight-bottom-6,()->{seeking=true;seek(mx);});
    }

    private void load(ShellDesign design) {
        zoomSpan=timelineOrigin=0;
        lanes.clear();
        session.load(design);
        page=Page.LAYERS;
        propScroll=treeScroll=0;
        camera.reset();
        playing=false;
        camera.time=flight()+Math.min(32,session.burst().duration()*.5f);
        changed();
    }
    private CurveDraft draft;
    private String colorDrag;
    private float hue,saturation,light;
    private long lastPointClick;
    private double lastPointX,lastPointY;
    private boolean syncingHex;
    private static final String[] CHANNELS={"gradient","size","glow","width","trail","twinkle"};

    private int studioW() { return Math.clamp(canvasWidth/2,188,222); }
    private int studioX() { return canvasWidth-studioW()-5; }
    private static final int SEEK_START=33;
    private int studioTitleHeight() { return draft==null?0:14; }
    private int studioY() { return (canvasHeight-214-studioTitleHeight())/2+studioTitleHeight(); }
    private int gainStart(int w) { return w/2+2; }

    private void studioText(GuiGraphics g,String value,int x,int y,int width,int color) {
        String visible=font.plainSubstrByWidth(value,width);
        text(g,value,x+(width-font.width(visible))/2,y,width,color);
    }
    private boolean picker() { return draft==null || draft.gradient(); }
    private void openStudio(String channel) {
        draft=new CurveDraft(session.row().layer(),channel);
        session.beginGesture();
        ask(Dialog.COLOR,tr("editor.color"),draft.colors.getFirst(),s->{});
    }
    private void flushDraft() {
        if (draft!=null && draft.dirty) draft.publish(session);
    }
    private void endStudio(boolean cancel) {
        colorDrag=null;
        orbit=false;
        lastPointClick=0;
        if (draft!=null) {
            session.endGesture(cancel);
            draft=null;
            playing=false;
        }
    }
    private void switchCurve(int direction) {
        flushDraft();
        var layer=session.row().layer();
        int count=layer.star()==ShellDesign.Star.twinkle || layer.effects().flicker()!=ShellDesign.Flicker.off?6:5;
        int index=Math.floorMod(Arrays.asList(CHANNELS).indexOf(draft.channel)+direction,count);
        draft=new CurveDraft(session.row().layer(),CHANNELS[index]);
        syncStop();
    }
    private void syncStop() {
        if (draft.gradient()) {
            String hex=draft.colors.get(draft.selected);
            setHex(hex);
            readHue(hex);
        }
        error="";
    }
    private void setHex(String hex) {
        syncingHex=true;
        try { edit.setValue(hex); } finally { syncingHex=false; }
    }
    private void readHue(String hex) {
        int rgb=rgb(hex);
        float[] hsv=java.awt.Color.RGBtoHSB(rgb>>16&255,rgb>>8&255,rgb&255,null);
        if (hsv[1]>0) hue=hsv[0];
        saturation=hsv[1];
        light=hsv[2];
    }
    private void hexChanged(String raw) {
        if (syncingHex || !picker()) return;
        String hex=raw.startsWith("#")?raw:"#"+raw;
        if (!hex.matches("#[0-9a-fA-F]{6}")) return;
        error="";
        readHue(hex);
        applyHex(hex);
    }
    private void applyHex(String hex) {
        if (draft!=null && !hex.equals(draft.colors.get(draft.selected))) {
            draft.colors.set(draft.selected,hex);
            draft.changed();
        }
    }
    private void paintRamp(GuiGraphics g,int x,int y,int w,int h,List<String> colors,ShellDesign.Curve curve) {
        var palette=Palette.from(colors);
        for (int i=0;i<w;i++) {
            float t=(float)i/(w-1);
            g.fill(x+i,y,x+i+1,y+h,0xff000000|palette.at(t,curve));
        }
    }

    private void studioDrag(double x,double y) {
        int w=studioW()-20;
        double px=x-studioX()-10,py=y-studioY();
        float t=(float)Math.clamp(px/(w-1),0,1);
        switch(colorDrag) {
            case "seek" -> {
                playing=false;
                camera.time=(float)Math.clamp((x-SEEK_START)/(studioX()-10-SEEK_START),0,1)*duration();
            }
            case "point" -> draft.move(t,draft.gradient()?draft.point().value():(float)((110-py)/40));
            case "gain" -> {
                int start=gainStart(w);
                draft.move(draft.point().time(),2*(float)Math.clamp((px-start)/(w-start-1),0,1));
            }
            case "sv","hue" -> {
                if (colorDrag.equals("hue")) hue=(float)Math.clamp((py-70)/59,0,1);
                else {
                    saturation=(float)Math.clamp(px/(w-93),0,1);
                    light=1-(float)Math.clamp((py-70)/59,0,1);
                }
                String hex=String.format(Locale.ROOT,"#%06X",java.awt.Color.HSBtoRGB(hue,saturation,light)&0xffffff);
                setHex(hex);
                applyHex(hex);
                error="";
            }
        }
    }
    private boolean studioClick(double x,double y,int key) {
        int w=studioW()-20;
        double px=x-studioX()-10,py=y-studioY();
        if (px< -3 || px>w+3) return false;
        if (draft!=null && py>=25 && py<=(draft.gradient()?47:114)) {
            long now=System.nanoTime();
            boolean twice=key==0 && now-lastPointClick<300_000_000L && Math.hypot(x-lastPointX,y-lastPointY)<4;
            lastPointClick=key==0 && !twice?now:0;
            lastPointX=x;
            lastPointY=y;
            if (twice && draft.insert((float)px/(w-1),(float)(110-py)/40)) {
                syncStop();
                return true;
            }
            int nearest=-1;
            double best=Double.MAX_VALUE;
            for (int i=0;i<draft.points.size();i++) {
                var p=draft.points.get(i);
                double dist=Math.hypot(px-p.time()*(w-1),draft.gradient()?0:py-(110-40*p.value()));
                if (dist<best) { nearest=i; best=dist; }
            }
            draft.selected=nearest;
            if (key==1 && best<=5) draft.remove();
            else if (key==0) colorDrag="point";
            syncStop();
            return true;
        }
        if (key!=0 || !picker()) return false;
        if (draft!=null && px>=gainStart(w) && py>=50 && py<=64) colorDrag="gain";
        else if (py>=70 && py<130 && px>=0 && px<w-92) colorDrag="sv";
        else if (py>=70 && py<130 && px>=w-88 && px<w-75) colorDrag="hue";
        else return false;
        studioDrag(x,y);
        return true;
    }

    private void hsv(GuiGraphics g,int x,int y,int w,float partial) {
        int side=w-92;
        for (int i=0;i<side;i++)
            g.fillGradient(x+i,y+70,x+i+1,y+130,java.awt.Color.HSBtoRGB(hue,(float)i/(side-1),1),0xff000000);
        for (int i=0;i<60;i++)
            g.fill(x+side+4,y+70+i,x+side+17,y+71+i,java.awt.Color.HSBtoRGB(i/59f,1,1));
        int a=x+Math.round(saturation*(side-1)), b=y+70+Math.round((1-light)*59);
        g.renderOutline(a-3,b-3,7,7,0xff000000);
        g.renderOutline(a-2,b-2,5,5,WHITE);
        g.renderOutline(x+side+3,y+69+Math.round(hue*59),15,3,WHITE);
        int r=x+w-70;
        panel(g,r,y+70,70,13,java.awt.Color.HSBtoRGB(hue,saturation,light),true);
        edit.render(g,mx,my,partial);
        text(g,"H "+Math.round(hue*360)+"°",r,y+105,70,INK);
        text(g,"S "+Math.round(saturation*100)+"%",r,y+114,70,INK);
        text(g,"V "+Math.round(light*100)+"%",r,y+123,70,INK);
        for (int i=0;i<SWATCHES.length;i++) {
            int col=SWATCHES[i], px=x+w*i/SWATCHES.length, end=x+w*(i+1)/SWATCHES.length;
            panel(g,px,y+136,end-px,12,0xff000000|col,true);
            hit(px,y+136,end-px,12,()->edit.setValue(String.format(Locale.ROOT,"#%06X",col)));
        }
    }

    private void drawStudio(GuiGraphics g,float partial) {
        int x=studioX()+10,y=studioY(),w=studioW()-20;
        int titleHeight=studioTitleHeight();
        panel(g,x-10,y-titleHeight,w+20,214+titleHeight,PAPER,false);
        if (draft!=null) text(g,tr("editor.fx.title"),x,y-titleHeight+6,w,INK);
        int bar=canvasHeight-16, end=studioX()-10;
        button(g,playing?"II":">",5,bar-7,21,16,this::toggle);
        panel(g,SEEK_START-3,bar-4,end-SEEK_START+6,10,0xff282932,true);
        int marker=SEEK_START+Math.round((end-SEEK_START)*camera.time/duration());
        int burst=SEEK_START+Math.round((float)(end-SEEK_START)*flight()/duration());
        g.fill(burst,bar-2,burst+1,bar+4,WHITE);
        g.fill(marker-2,bar-5,marker+2,bar+6,GOLD);
        if (my>=bar-7 && my<bar+9) {
            if (mx>=5 && mx<26) hoverText=tr(playing?"editor.pause":"editor.play");
            else if (mx>=SEEK_START-3 && mx<=end+3) hoverText=Math.round(camera.time)+" t";
        }
        if (draft==null) {
            text(g,label,x,y+10,w,INK);
            text(g,tr("editor.hsv_help"),x,y+32,w,INK);
            hsv(g,x,y,w,partial);
        } else {
            button(g,"<",x,y+6,16,16,()->switchCurve(-1));
            button(g,tr("editor.fx."+draft.channel),x+17,y+6,w-34,16,()->switchCurve(1));
            button(g,">",x+w-16,y+6,16,16,()->switchCurve(1));
            var curve=draft.curve();
            var pt=draft.point();
            String position=Math.round(pt.time()*100)+"%";
            String amount=Math.round(pt.value()*100)+"%";
            int mid=gainStart(w);
            if (draft.gradient()) {
                paintRamp(g,x,y+28,w,14,draft.colors,curve);
                studioText(g,tr("editor.fx.position")+"  "+position,x,y+54,mid-4,INK);
                panel(g,x+mid,y+50,w-mid,15,0xff30323b,true);
                int fill=Math.round((w-mid-4)*pt.value()/2);
                g.fill(x+mid+2,y+52,x+mid+2+fill,y+63,0xff516a98);
                studioText(g,tr("editor.fx.gain")+"  "+amount,x+mid+2,y+54,w-mid-4,WHITE);
                hsv(g,x,y,w,partial);
            } else {
                panel(g,x-3,y+26,w+6,89,0xff242633,true);
                for (int i=0;i<=4;i++) {
                    int gx=x+i*(w-1)/4,gy=y+30+i*20;
                    g.fill(gx,y+30,gx+1,y+111,0xff454855);
                    g.fill(x,gy,x+w,gy+1,i==2?0xff777a88:0xff454855);
                }
                int prev=y+110-Math.round(curve.at(0)*40);
                for (int i=0;i<w;i++) {
                    int next=y+110-Math.round(curve.at((float)i/(w-1))*40);
                    g.fill(x+i,Math.min(prev,next),x+i+1,Math.max(prev,next)+1,GOLD);
                    prev=next;
                }
                boolean tail=draft.channel.equals("width") || draft.channel.equals("trail");
                g.fill(x+mid-3,y+119,x+mid-2,y+146,0xff949494);
                studioText(g,tr(tail?"editor.fx.tail_age":"editor.fx.age"),x,y+121,mid-4,INK);
                studioText(g,tr("editor.fx."+draft.channel),x+mid,y+121,w-mid,INK);
                studioText(g,position,x,y+135,mid-4,0xff233d61);
                studioText(g,amount,x+mid,y+135,w-mid,0xff233d61);
            }
            var row=session.row();
            float age=camera.time-flight()-row.start();
            if (!draft.channel.equals("width") && !draft.channel.equals("trail") && age>=0 && age<row.layer().life()) {
                int cursor=x+Math.round((w-1)*age/row.layer().life());
                g.fill(cursor,y+27,cursor+1,y+(draft.gradient()?40:111),0xccffffff);
            }
            for (int i=0;i<draft.points.size();i++) {
                var p=draft.points.get(i);
                int a=x+Math.round(p.time()*(w-1)),b=y+(draft.gradient()?42:110-Math.round(p.value()*40));
                g.fill(a-3,b-3,a+4,b+4,i==draft.selected?GOLD:0xff101010);
                g.fill(a-2,b-2,a+3,b+3,draft.gradient()?rgb(draft.colors.get(i)):WHITE);
            }
            button(g,"+",x,y+152,17,16,draft.points.size()<16?()->{draft.add();syncStop();}:null);
            button(g,"-",x+18,y+152,17,16,draft.points.size()>2?()->{draft.remove();syncStop();}:null);
            int bw=(w-36)/3;
            button(g,tr("editor.fx."+draft.mode),x+36,y+152,bw-1,16,()->{
                var modes=ShellDesign.Blend.values();
                draft.mode=modes[(draft.mode.ordinal()+1)%modes.length];
                draft.changed();
            });
            button(g,tr("editor.fx.reverse"),x+36+bw,y+152,bw-1,16,()->{draft.reverse();syncStop();});
            button(g,tr("editor.reset"),x+36+2*bw,y+152,bw,16,()->{draft.reset();syncStop();});
        }
        text(g,error.isEmpty()?tr(draft==null?"editor.fx.hsv":"editor.fx.drag"):error,x,y+174,w,error.isEmpty()?INK:0xff991111);
        button(g,tr("editor.cancel"),x,y+189,w/2-1,17,this::dismiss);
        button(g,tr("editor.ok"),x+w/2+1,y+189,w/2-1,17,this::accept);
    }

    private int boxWidth() { return Math.min(dialog == Dialog.CRAFT || dialog == Dialog.RANK ? 392 : 320,canvasWidth-20); }
    private int boxHeight() {
        return switch (dialog) {
            case LIBRARY -> 212;
            case RANK -> 221;
            case CRAFT -> cost == null ? 143 : 221;
            case IMPORT -> 214;
            case COLOR -> 214;
            default -> 93;
        };
    }
    private void createInput(String value) {
        int w=boxWidth(), x=(canvasWidth-w)/2, y=(canvasHeight-boxHeight())/2;
        if (dialog==Dialog.COLOR) {
            colorDrag=null;
            edit=new EditBox(font,studioX()+studioW()-80,studioY()+85,70,17,Component.literal(label));
            edit.setMaxLength(7);
            setHex(value);
            if (value.matches("#?[0-9a-fA-F]{6}")) readHue(value.startsWith("#")?value:"#"+value);
            edit.setResponder(this::hexChanged);
            edit.setFocused(true);
            return;
        }
        int inputWidth=dialog==Dialog.CRAFT?w-26-casingWidth(w):w-20;
        edit=new EditBox(font,x+10,y+22,inputWidth,18,Component.literal(label));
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
    private void dismiss() { endStudio(true); dialog=null;edit=null;error="";hits.clear(); }
    private void browse(Kind kind) {
        try { files=library.names(kind); }
        catch (java.io.IOException e) { throw new IllegalArgumentException(tr("editor.read_dir")); }
        browsing=kind;
        placement=DesignSession.Placement.AFTER;
        swatchCache.clear();
        fileScroll=0;
        ask(Dialog.LIBRARY,tr("editor.library",tr(kind.label)),"",name->{
            try {
                if (kind==Kind.LAYER) applyLayer(library.layer(name));
                else {
                    session.applyColors(library.colors(name),library.gradient(name));
                    info(tr("editor.colors_applied"));
                }
            } catch (java.io.IOException e) { throw new IllegalArgumentException(tr("editor.read_error")); }
        });
    }

    private void applyLayer(ShellDesign.Layer snapshot) {
        session.applyTemplate(snapshot,placement);
        select(session.index());
        changed();
        info(tr("editor.layer_applied"));
    }

    private void savePreset(Kind kind) {
        var snapshot=session.row().layer();
        ask(Dialog.NAME,tr("editor.save",tr(kind.label)),"",name->{
            if (Files.exists(library.path(kind,name),LinkOption.NOFOLLOW_LINKS)) {
                ask(Dialog.REPLACE,tr("editor.replace_file"),name,ignored->writePreset(kind,name,snapshot,true));
                edit.setEditable(false);
            } else writePreset(kind,name,snapshot,false);
        });
    }

    private void writePreset(Kind kind,String name,ShellDesign.Layer snapshot,boolean replace) {
        try {
            library.save(kind,name,snapshot,replace);
            info(tr("editor.saved")+PresetLibrary.DIRECTORY.resolve(kind.folder).resolve(name+".json"));
        } catch (java.io.IOException e) { throw new IllegalArgumentException(tr("editor.save_error")); }
    }

    private void importHeld() {
        var player=minecraft.player;
        String json=CustomShell.read(player.getMainHandItem());
        if (json.isEmpty()) json=CustomShell.read(player.getOffhandItem());
        if (json.isEmpty()) throw new IllegalArgumentException(tr("editor.hold"));
        load(ShellData.design(json));
        dismiss();
        info(tr("editor.held_loaded"));
    }

    private void importFile() {
        files=DesignLibrary.imports();
        fileScroll=0;
        ask(Dialog.IMPORT,tr("editor.import_title")+DesignLibrary.FIREWORKS.toString().replace(java.io.File.separatorChar, '/'),"",id->{
            try {
                var design=DesignLibrary.read(id);
                load(design);
                saved=design;
                info(tr("editor.imported")+design.name());
            } catch (java.io.IOException ex) { throw new IllegalArgumentException(ex.getMessage()); }
        });
    }
    private void exportFile() {
        ask(Dialog.EXPORT,tr("editor.export_title"),session.design().name(),id->write(id,false));
    }
    private void write(String id,boolean replace) {
        var path=DesignerFiles.file(id);
        if (!replace && Files.exists(path)) {
            ask(Dialog.REPLACE,tr("editor.replace_file"),id,s->write(id,true));
            edit.setEditable(false);
            return;
        }
        try {
            DesignerFiles.write(path,session.design(),replace);
            saved=session.design();
            info(tr("editor.exported")+DesignLibrary.FIREWORKS.resolve(id+".json"));
        } catch (java.io.IOException ex) { throw new IllegalArgumentException(ex.getMessage()); }
    }
    private void accept() {
        guard(()->{
            if (dialog==Dialog.COLOR) {
                if (picker() && !edit.getValue().matches("#?[0-9a-fA-F]{6}"))
                    throw new IllegalArgumentException(tr("preset.hex"));
                flushDraft();
                endStudio(false);
            }
            Dialog current=dialog;
            submit.accept(edit.getValue().trim());
            if (dialog==current) { changed(); dismiss(); }
        });
    }
    @Override public void onFilesDrop(List<Path> paths) {
        if (dialog==Dialog.COLOR) return;
        if (paths.size()!=1) {info(tr("editor.drop"));return;}
        try {
            var path=paths.getFirst();
            var root=com.google.gson.JsonParser.parseString(DesignerFiles.readText(path)).getAsJsonObject();
            if (root.has("layer")) {
                if (dialog!=Dialog.LIBRARY || browsing!=Kind.LAYER) placement=DesignSession.Placement.AFTER;
                applyLayer(PresetLibrary.layer(path));
                dismiss();
                return;
            }
            if (root.has("colors")) {
                session.applyColors(PresetLibrary.colors(path),PresetLibrary.gradient(root));
                dismiss();
                info(tr("editor.keep"));
                return;
            }
            var design=ShellDesign.parse(root.toString());
            dismiss();
            load(design);
            info(tr("editor.imported")+design.name());
        } catch (Exception ex) { dismiss(); info(tr("editor.failed")+ex.getMessage()); }
    }
    private void drawMaterials(GuiGraphics g, int x, int y, int w) {
        int quantity;
        try { quantity = Integer.parseInt(edit.getValue().trim()); }
        catch (NumberFormatException ignored) { quantity = 0; }
        if (!ShellCost.validQuantity(quantity)) {
            text(g,tr("editor.range"),x+10,y+70,w-20,INK);
            return;
        }
        var inventory = minecraft.player.getInventory();
        var rows = List.copyOf(cost.required(quantity).entrySet());
        int pages = Math.ceilDiv(rows.size(), 5);
        text(g,tr("editor.cost"),x+10,y+70,w-140,INK);
        int max = cost.limit(inventory);
        button(g,tr("editor.maximum",max),x+w-131,y+65,62,16,
            max > 0 ? () -> edit.setValue(Integer.toString(max)) : null);
        button(g,"<",x+w-65,y+65,15,16,costPage > 0 ? () -> costPage-- : null);
        center(g,(costPage+1)+"/"+pages,x+w-50,y+70,25,INK);
        button(g,">",x+w-25,y+65,15,16,costPage+1 < pages ? () -> costPage++ : null);
        for (int i=0; i<5 && costPage*5+i<rows.size(); i++) {
            var row = rows.get(costPage*5+i);
            int have = ShellCost.available(inventory,row.getKey());
            int need = row.getValue();
            int color = have < need ? 0xff991111 : INK;
            int top = y + 82 + i * 16;
            int nameWidth = (w - 119) / 2;
            if (have < need || i % 2 == 0)
                g.fill(x+10,top,x+w-10,top+16,have < need ? 0x20aa0000 : 0x10000000);
            var item = row.getKey();
            g.renderItem(item.getDefaultInstance(),x+11,top);
            text(g,item.getDescription().getString(),x+31,top+4,nameWidth,color);
            var uses = cost.purposes(item);
            String purpose = uses.stream().map(key -> tr("material."+key) +
                (uses.size() > 1 && quotedRules.price()==1 ? " ×" + need / uses.size() : ""))
                .collect(java.util.stream.Collectors.joining(" + "));
            text(g,purpose,x+35+nameWidth,top+4,nameWidth,0xff384669);
            text(g,have+" / "+need,x+w-80,top+4,70,color);
        }
    }

    private void modal(GuiGraphics g,float partial) {
        hits.clear();
        rails.clear();
        if (dialog==Dialog.COLOR) { drawStudio(g,partial); return; }
        int w=boxWidth(),h=boxHeight(),x=(canvasWidth-w)/2,y=(canvasHeight-h)/2;
        g.fill(0,0,canvasWidth,canvasHeight,0xaf000000);
        panel(g,x,y,w,h,PAPER,false);
        text(g,label,x+10,y+8,dialog==Dialog.CRAFT?w-26-casingWidth(w):w-20,INK);
        if (dialog==Dialog.RANK) {
            drawRanks(g,x,y,w,h);
            return;
        }
        edit.render(g,mx,my,partial);
        if (dialog==Dialog.CRAFT) {
            int cw=casingWidth(w);
            appearance(g,x+w-10-cw,y+21,cw);
            for (int i=0;i<QUANTITIES.length;i++) {
                String amount=Integer.toString(QUANTITIES[i]);
                button(g,amount,x+10+i*(w-20)/6,y+45,(w-20)/6-2,17,()->edit.setValue(amount));
            }
            if (cost == null) text(g,tr(quotedCreative?"editor.creative":"editor.free"),x+11,y+71,w-22,INK);
            else drawMaterials(g,x,y,w);
            text(g,tr("editor.cancel_batch"),x+11,y+h-57,w-22,INK);
        } else if (dialog==Dialog.LIBRARY) {
            if (browsing==Kind.LAYER) {
                String[] labels={tr("editor.after_layer"),tr("editor.as_child"),tr("editor.replace")};
                for (var mode:DesignSession.Placement.values()) {
                    int i=mode.ordinal();
                    tab(g,labels[i],x+10+i*(w-20)/3,(w-20)/3-2,y+43,placement==mode,()->placement=mode);
                }
            } else text(g,tr("editor.only_colors"),x+12,y+47,w-24,INK);
            for (int i=0;i<6 && fileScroll+i<files.size();i++) {
                String name=files.get(fileScroll+i);
                int py=y+62+i*17;
                int sw=browsing==Kind.COLORS?62:0;
                button(g,name.startsWith("@")?"@"+tr("preset."+name.substring(1)):name,x+10,py,w-22-sw,16,()->edit.setValue(name));
                if (sw>0) {
                    var colors=swatchCache.computeIfAbsent(name,key->{
                        try { return library.colors(key); }
                        catch (Exception bad) { return List.of(); }
                    });
                    int px=x+w-11-sw;
                    for (int k=0;k<colors.size();k++)
                        g.fill(px+k*60/colors.size(),py+1,px+(k+1)*60/colors.size(),py+15,rgb(colors.get(k)));
                    hit(px,py,60,16,()->edit.setValue(name));
                }
            }
            scrollMark(g,x+w-9,y+62,100,fileScroll,files.size(),6,v->fileScroll=v);
        } else if (dialog==Dialog.IMPORT) {
            for(int i=0;i<6 && fileScroll+i<files.size();i++) {
                String id=files.get(i+fileScroll);
                button(g,id.startsWith("@")?"@"+tr("firework."+id.substring(1)):id,x+10,y+45+i*17,w-22,16,()->{edit.setValue(id);accept();});
            }
            scrollMark(g,x+w-9,y+45,100,fileScroll,files.size(),6,v->fileScroll=v);
            button(g,tr("editor.held"),x+10,y+149,w-20,16,this::importHeld);
        }
        text(g,error,x+9,y+h-42,w-18,0xff991111);
        button(g,tr("editor.cancel"),x+9,y+h-26,(w-22)/2,19,this::dismiss);
        button(g,dialog==Dialog.REPLACE?tr("editor.overwrite"):tr("editor.ok"),x+w/2+2,y+h-26,(w-22)/2,19,this::accept);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        long now=System.nanoTime();
        if (playing) camera.time=(camera.time+(now-clock)*2e-8f)%duration();
        updateDrag();
        updateTimeEdit(now);
        if (draft!=null && draft.dirty) guard(this::flushDraft);
        clock=now; mx=(int)(mouseX/uiScale);my=(int)(mouseY/uiScale);
        g.pose().pushPose();
        g.pose().scale(uiScale,uiScale,1);
        try {
            drawEditor(g,partial,now);
        } finally {
            g.pose().popPose();
        }
    }

    private void drawEditor(GuiGraphics g,float partial,long now) {
        hits.clear();
        rails.clear();
        controls.clear();
        tip=null;
        if (dialog==Dialog.CRAFT && quoteChanged()) {
            dismiss();
            info(tr("editor.rules_changed"));
        }
        hoverText=null;
        g.fill(0,0,canvasWidth,canvasHeight,0xff19191c);
        if (dialog!=Dialog.COLOR) {
            header(g);
            if (!expandedTimeline) {
                tree(g);
                properties(g);
            }
        }
        viewport(g);
        if (dialog!=Dialog.COLOR) timeline(g);
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0,0,100);
        if (dialog!=null) {
            hoverText=null;
            modal(g,partial);
        }
        else if (now<noticeUntil) {
            int w=Math.min(canvasWidth-12,font.width(notice)+12);
            int x=(canvasWidth-w)/2;
            g.fill(x,bottom-21,x+w,bottom-4,0xf0161322);
            text(g,notice,x+5,bottom-17,w-10,GOLD);
        }
        if (dialog==null && (dial!=null || tip!=null)) hoverText=null;
        if (hoverText!=null) {
            int w=Math.min(canvasWidth-8,font.width(hoverText)+8);
            int x=Math.clamp(mx+5,4,canvasWidth-w-4);
            int y=my<22?my+14:my-17;
            g.fill(x,y,x+w,y+14,0xff131324);
            g.drawString(font,font.plainSubstrByWidth(hoverText,w-8),x+4,y+3,WHITE,false);
        }
        if (dialog==null) parameterOverlay(g,now);
        g.pose().popPose();
    }

    @Override public boolean mouseClicked(double x,double y,int key) {
        x/=uiScale; y/=uiScale;
        mx=(int)x; my=(int)y;
        if (dragging!=null || timeEdit!=null || sliding!=null) return true;
        if (key==0 && dial==null) for (var rail:rails) {
            if (!rail.contains(x,y)) continue;
            sliding=rail;
            thumbGrab=y>=rail.thumb && y<rail.thumb+rail.size?y-rail.thumb:rail.size*.5;
            slide(y);
            return true;
        }
        if (key==0 && dialog==null && dial==null && y>=barY && x>=barLeft-2 && beginTimeEdit(x,y)) return true;
        if (dial!=null) {
            if (key==0 && Math.hypot(x-dialX,y-dialY)<=42) beginDrag(dial,x,y,false);
            else dial=null;
            return true;
        }
        if (dialog==null && clickControl(x,y,key)) return true;
        if (dialog==Dialog.COLOR) {
            if (key==0 && x<studioX()-4 && !(x<SEEK_START-3 && y>=canvasHeight-25)) {
                if (y>=canvasHeight-25) { colorDrag="seek"; studioDrag(x,y); }
                else orbit=true;
                return true;
            }
            if (studioClick(x,y,key)) return true;
        }
        if (dialog!=null && dialog!=Dialog.RANK && picker() && edit.mouseClicked(x,y,key)) return true;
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
        if (dialog==null && (expandedTimeline || (x>left && x<right)) && y>top && y<bottom) orbit=true;
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int key,double dx,double dy) {
        x/=uiScale; y/=uiScale;
        dx/=uiScale; dy/=uiScale;
        if (sliding!=null) { slide(y); return true; }
        if (orbit && dialog==Dialog.COLOR) {
            camera.yaw+=dx*.014f;
            camera.pitch=Math.clamp(camera.pitch+(float)dy*.014f,-1.56f,1.56f);
            return true;
        }
        if (colorDrag!=null) { studioDrag(x,y); return true; }
        if (dialog!=null) return dialog==Dialog.RANK || !picker() || edit.mouseDragged(x,y,key,dx,dy);
        if (timeEdit!=null) {
            if (key==0) timeMouse=x;
            return true;
        }
        if (dragging!=null && key==0) {
            pointerX=x; pointerY=y;
            moved |= Math.abs(x-startX)>=3;
            return true;
        }
        if (dial!=null) return true;
        if (seeking) seek(x);
        if (orbit) {
            camera.yaw+=dx*.014f;
            camera.pitch=Math.clamp(camera.pitch+(float)dy*.014f,-1.56f,1.56f);
        }
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int key) {
        colorDrag=null;
        if (key==0) sliding=null;
        if (key==0 && timeEdit!=null) {
            timeMouse=x/uiScale;
            updateTimeEdit(clock);
            finishTimeEdit(false);
        }
        if (key==0 && dragging!=null) {
            var field=dragging;
            pointerX=x/uiScale; pointerY=y/uiScale;
            updateDrag();
            finishDrag(false);
            if (!moved && editOnClick)
                ask(Dialog.VALUE,field.label,decimal(field.value),s->value(field,s));
        }
        orbit=seeking=false;
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        x/=uiScale; y/=uiScale;
        if (dragging!=null || dial!=null || timeEdit!=null || sliding!=null) return true;
        if (dialog==Dialog.COLOR) {
            if (x<studioX()) camera.zoom=Math.clamp(camera.zoom*(float)Math.pow(1.12,dy),.05f,8f);
            return true;
        }
        int change=dy>0?-1:1;
        if (dialog==Dialog.CRAFT && cost!=null)
            costPage=Math.clamp(costPage+change,0,(cost.required(1).size()-1)/5);
        else if (dialog!=null) fileScroll=Math.clamp(fileScroll+change,0,Math.max(0,files.size()-6));
        else if (y>=bottom) {
            if (hasControlDown()) zoomTimeline(Math.max(x,barLeft),dy);
            else if (hasShiftDown()) timelineOrigin=Math.clamp(timelineOrigin+change*span()*.2,0,duration()-span());
            else firstLane=Math.clamp(firstLane+change,0,session.rows().size()-visibleLanes());
        }
        else if (!expandedTimeline && x<=left) treeScroll=Math.clamp(treeScroll+change,0,Math.max(0,session.rows().size()-treeLines()));
        else if (!expandedTimeline && x>=right) propScroll=Math.clamp(propScroll+change,0,maxProp);
        else camera.zoom=Math.clamp(camera.zoom*(float)Math.pow(1.12,dy),.05f,8f);
        return true;
    }
    @Override public boolean charTyped(char c,int modifiers) {
        return dialog!=null && dialog!=Dialog.RANK && picker() && edit.charTyped(c,modifiers);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (sliding!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) sliding=null;
            return true;
        }
        if (timeEdit!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) finishTimeEdit(true);
            return true;
        }
        if (dragging!=null || dial!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) finishDrag(true);
            return true;
        }
        if (dialog!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) dismiss();
            else if (dialog==Dialog.RANK) return true;
            else if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) accept();
            else if (picker()) edit.keyPressed(key,scan,modifiers);
            return true;
        }
        if (expandedTimeline && key==GLFW.GLFW_KEY_ESCAPE) { toggleTimeline(); return true; }
        if (key==GLFW.GLFW_KEY_SPACE) toggle();
        else if (key==GLFW.GLFW_KEY_LEFT || key==GLFW.GLFW_KEY_RIGHT) {
            playing=false;
            camera.time=Math.clamp(camera.time+(key==GLFW.GLFW_KEY_LEFT?-1:1),0f,(float)duration());
        } else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_Z) {session.undo();changed();}
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_C) copyLayer();
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_V) guard(this::pasteLayer);
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_Y) {session.redo();changed();}
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_S) exportFile();
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL)!=0 && key==GLFW.GLFW_KEY_O) importFile();
        else return super.keyPressed(key,scan,modifiers);
        return true;
    }
}
