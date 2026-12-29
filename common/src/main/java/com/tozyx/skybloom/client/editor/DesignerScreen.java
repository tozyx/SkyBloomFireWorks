package com.tozyx.skybloom.client.editor;

import com.google.gson.JsonPrimitive;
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
    private static final String[] SHAPES={"editor.sphere","editor.ring","editor.cross","editor.palm","editor.fan","editor.cluster","editor.wreath","editor.canopy","editor.fountain"};
    private static final String[] STARS={"editor.plain","editor.willow","editor.twinkle","editor.bees","editor.shift","editor.crackle"};
    private static ShellDesign.Layer copiedLayer;
    private static final int[] SWATCHES={0xfff8dd,0xffce42,0xff8629,0xff3458,0xff65be,0xbd75ff,
        0x6465ff,0x319fff,0x33edff,0x30efac,0x99eb42,0xffffff};
    private static DesignSession project;
    private static ShellDesign saved;
    private ShellCost cost;
    private int costPage;
    private final DesignSession session;
    private final DesignViewport camera = new DesignViewport();
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable run) {
        boolean contains(double a,double b) { return a>=x && a<x+w && b>=y && b<y+h; }
    }
    private record Field(String label,String key,Number value,String step) {}
    private enum Dialog { VALUE, COLOR, IMPORT, EXPORT, REPLACE, NAME, CRAFT, RANK, LIBRARY }
    private enum Section {
        STAR("editor.star_traits"), BASIC("editor.basic"), MOTION("editor.motion"), LIGHT("editor.glow"), SPLIT("editor.split_group"),
        FLIGHT("editor.flight"), LIFT_LIGHT("editor.lift_trail"), SMOKE("editor.smoke_style"), DRIFT("editor.smoke_motion"), FLASH("editor.flash_group"),
        APPEARANCE("editor.appearance");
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
        bottom=canvasHeight-Math.clamp(canvasHeight/5,48,76);
        barLeft=65; barRight=canvasWidth-9; barY=bottom+18;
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
            badgeTip=name+progress+" · "+tr("editor.rank_title");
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
            String data=ShellData.of(session.design()).json();
            CustomShell.send.accept(new CustomShell.Craft(data,quantity));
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
            text(g,(n+1)+" "+tr(SHAPES[l.shape().ordinal()])+(l.star()==ShellDesign.Star.plain?"":"·"+tr(STARS[l.star().ordinal()])),px+11,py+4,left-px-34,l.hidden()?0xff999999:chosen?GOLD:WHITE);
            hit(8,py,w-17,16,()->select(index));
            icon(g,l.hidden()?EYE_OFF:EYE,left-26,py,l.hidden()?0xff989898:WHITE,GOLD,()->{
                session.toggleHidden(index);
                info(l.hidden()?tr("editor.shown"):tr("editor.hidden"));
            });
        }
        scrollMark(g,left-9,y,h,treeScroll,session.rows().size(),treeLines());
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
    private void scrollMark(GuiGraphics g,int x,int y,int h,int offset,int total,int shown) {
        if (total<=shown) return;
        int size=Math.max(6,h*shown/total);
        int pos=y+(h-size)*offset/(total-shown);
        g.fill(x,y,x+2,y+h,0xff666666);
        g.fill(x,pos,x+2,pos+size,0xffefefef);
    }
    private int rgb(String color) { return 0xff000000 | Integer.parseInt(color.substring(1),16); }

    private void group(List<Field> rows,Section section,Field... controls) {
        rows.add(new Field(tr(section.label),null,section.ordinal(),""));
        if (!folded.contains(section)) Collections.addAll(rows,controls);
    }

    private List<Field> fields() {
        var l=session.row().layer();
        var list=new ArrayList<Field>();
        Field special=switch (l.star()) {
            case plain -> null;
            case willow -> new Field(tr("editor.embers"),"embers",l.embers(),"5");
            case twinkle -> new Field(tr("editor.rate"),"twinkleRate",l.twinkleRate(),".1");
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
        int labelWidth=Math.clamp(w-82,44,70);
        text(g,f.label,x,y+3,labelWidth-1,INK);
        button(g,"-",x+labelWidth,y,13,15,()->step(f,-1));
        button(g,"+",x+w-13,y,13,15,()->step(f,1));
        panel(g,x+labelWidth+14,y,w-labelWidth-28,15,0xff252525,true);
        center(g,v,x+labelWidth+16,y+4,w-labelWidth-32,WHITE);
        hit(x+labelWidth+14,y,w-labelWidth-28,15,()->ask(Dialog.VALUE,f.label,v,s->value(f,s)));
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

    private int appearance(GuiGraphics g,int x,int y,int w) {
        if (bottom-y>=58) {
            if (!heading(g,x,y,w,Section.APPEARANCE)) return y+16;
            y+=16;
        }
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
            boolean selected=style==design.casing();
            boolean hover=mx>=a && mx<b && my>=y && my<y+20;
            g.fill(a,y,b,y+20,selected?GOLD:hover?WHITE:0xff343434);
            g.fill(a+1,y+1,b-1,y+19,selected?0xff515e80:hover?0xff636778:0xff252630);
            if (hover) hoverText=tr("editor.casing_"+style.name());
            hit(a,y,b-a,20,()->session.casing(style));
        }
        // Keep the item depth below dialogs and hover labels.
        g.pose().pushPose();
        g.pose().translate(0,0,-100);
        for (int i=0;i<CASINGS.length;i++)
            g.renderItem(casingIcons[i],x+(2*i+1)*w/(2*CASINGS.length)-8,y+2);
        g.pose().popPose();
        return y+22;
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
        button(g,restricted(Research.shape(layer.shape()))+tr("editor.shape")+tr(SHAPES[shape])+"  >",x,top+18,w,16,()->{
            session.change(o->o.addProperty("shape",ShellDesign.Shape.values()[(shape+1)%SHAPES.length].name()));
            changed();
        });
        button(g,restricted(Research.star(layer.star()))+tr("editor.star")+tr(STARS[layer.star().ordinal()])+"  >",x,top+36,w,16,()->{
            var stars=ShellDesign.Star.values();
            session.change(o->o.addProperty("star",stars[(layer.star().ordinal()+1)%stars.length].name()));
            folded.remove(Section.STAR);
            propScroll=0;
            changed();
        });
        goalHover(Research.shape(layer.shape()),x,top+18,w,16);
        goalHover(Research.star(layer.star()),x,top+36,w,16);
        var colors=layer.colors();
        int strip=w-30;
        for (int i=0;i<colors.size();i++) {
            int idx=i, a=x+i*strip/colors.size(), b=x+(i+1)*strip/colors.size();
            g.fill(a,top+55,b,top+68,mx>=a&&mx<b&&my>=top+55&&my<top+68?WHITE:0xff292929);
            g.fill(a+1,top+56,b,top+67,rgb(colors.get(i)));
            hit(a,top+55,b-a,13,()->ask(Dialog.COLOR,tr("editor.stop")+(idx+1),colors.get(idx),v->{
                String hex=v.startsWith("#")?v:"#"+v;
                session.change(o->o.getAsJsonArray("colors").set(idx,new JsonPrimitive(hex)));
            }));
        }
        button(g,"+",x+w-29,top+54,14,15,colors.size()==16?null:()->session.change(o->o.getAsJsonArray("colors").add("#FFFFFF")));
        button(g,"-",x+w-14,top+54,14,15,colors.size()==2?null:()->session.change(o->o.getAsJsonArray("colors").remove(colors.size()-1)));
        button(g,tr("editor.palettes"),x,top+71,w/2-1,15,()->browse(Kind.COLORS));
        button(g,tr("editor.save_colors"),x+w/2+1,top+71,w-w/2-1,15,()->savePreset(Kind.COLORS));
        int fieldTop=appearance(g,x,top+89,w);
        drawFields(g,x,fieldTop,w,fields());
    }

    private void drawFields(GuiGraphics g,int x,int start,int w,List<Field> fields) {
        int rows=Math.max(1,(bottom-start-4)/16);
        maxProp=Math.max(0,fields.size()-rows);
        propScroll=Math.clamp(propScroll,0,maxProp);
        for (int i=0;i<rows && i+propScroll<fields.size();i++) {
            var f=fields.get(i+propScroll);
            int y=start+i*16;
            if (f.key==null) heading(g,x,y,w,Section.values()[f.value.intValue()]);
            else numeric(g,x,y,w,f);
        }
        scrollMark(g,canvasWidth-7,start,rows*16,propScroll,fields.size(),rows);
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
        button(g,tr("editor.home"),x+w-39,y+3,36,14,camera::reset);
        if (dialog==null && System.nanoTime()>=noticeUntil) center(g,w>162?tr("editor.drag_zoom"):tr("editor.rotate"),x,y+h-13,w,0xffb0bbd4);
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
        panel(g,2,bottom,canvasWidth-4,canvasHeight-bottom-2,PAPER,false);
        button(g,playing?tr("editor.pause"):tr("editor.play"),7,bottom+5,33,16,this::toggle);
        button(g,"|<",42,bottom+5,19,16,()->{ camera.time=0;playing=false; });
        center(g,Math.round(camera.time)+" t",6,bottom+27,55,WHITE);
        int duration=duration();
        int step=Math.max(10,10*(int)Math.ceil(duration*3.6/(barRight-barLeft)));
        panel(g,barLeft-2,barY-2,barRight-barLeft+4,canvasHeight-barY-3,0xff2e3039,true);
        for(int t=0;t<=duration;t+=step) {
            int pos=at(t);
            String stamp=(t/20f)+"s";
            if (pos+font.width(stamp)<=barRight) text(g,stamp,pos,bottom+5,barRight-pos,INK);
            g.fill(pos,barY,pos+1,canvasHeight-7,0xff555763);
        }
        int available=canvasHeight-7-barY;
        int lanes=Math.min(session.rows().size(),Math.max(1,available/5));
        int first=Math.max(0,session.index()-lanes+1);
        for(int i=0;i<lanes;i++) {
            var row=session.rows().get(i+first);
            var l=row.layer();
            int start=flight()+row.start();
            int a=at(start), b=at(start+l.life()), c=at(start+l.life()+l.trail());
            int y=barY+i*available/lanes+1;
            int h=Math.min(10,available/lanes-2);
            int color=l.hidden()?0xff666666:rgb(l.colors().get(l.colors().size()/2));
            g.fill(a,y,Math.max(a+1,c),y+h,0xff000000 | ((color&0xfefefe)>>1));
            g.fill(a,y,Math.max(a+1,b),y+h,color);
            if (i+first==session.index()) g.fill(a,y,Math.max(a+1,b),y+1,WHITE);
        }
        int split=at(flight());
        String trail=session.design().launch().trailColor();
        int color=trail.equals("auto")?GOLD:rgb(trail);
        g.fill(barLeft,barY+1,split,barY+5,color);
        g.fill(split,barY,split+1,canvasHeight-6,0xffc6c6c6);
        var d=session.design();
        if(d.launchSmoke().duration()>0) {
            g.fill(barLeft,barY+7,split,barY+10,0xff8792aa);
            g.fill(split,barY-2,at(flight()+d.launchSmoke().duration()),barY,0xff8792aa);
        }
        if(d.burstSmoke().duration()>0)g.fill(split,canvasHeight-6,at(flight()+d.burstSmoke().duration()),canvasHeight-4,0xff8792aa);
        if (page==Page.FLASH && d.flash().brightness()>0) {
            int end=at(flight()+session.design().flash().duration());
            g.fill(split,barY-3,end,barY,0xff000000|session.design().flashRgb());
        }
        int pos=at(camera.time);
        g.fill(pos,barY-4,pos+1,canvasHeight-6,WHITE);
        g.fill(pos-2,barY-4,pos+3,barY,GOLD);
        hit(barLeft-2,bottom+3,barRight-barLeft+4,canvasHeight-bottom-6,()->{seeking=true;seek(mx);});
    }

    private void load(ShellDesign design) {
        session.load(design);
        page=Page.LAYERS;
        propScroll=treeScroll=0;
        camera.reset();
        playing=false;
        camera.time=flight()+Math.min(32,session.burst().duration()*.5f);
        changed();
    }
    private int boxWidth() { return Math.min(dialog == Dialog.CRAFT || dialog == Dialog.RANK ? 392 : 320,canvasWidth-20); }
    private int boxHeight() {
        return switch (dialog) {
            case LIBRARY -> 212;
            case RANK -> 221;
            case CRAFT -> cost == null ? 143 : 221;
            case IMPORT -> 214;
            case COLOR -> 117;
            default -> 93;
        };
    }
    private void createInput(String value) {
        int w=boxWidth(), x=(canvasWidth-w)/2, y=(canvasHeight-boxHeight())/2;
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
                    session.applyColors(library.colors(name));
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
            Dialog current=dialog;
            submit.accept(edit.getValue().trim());
            if (dialog==current) { changed(); dismiss(); }
        });
    }
    @Override public void onFilesDrop(List<Path> paths) {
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
                session.applyColors(PresetLibrary.colors(path));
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
        int w=boxWidth(),h=boxHeight(),x=(canvasWidth-w)/2,y=(canvasHeight-h)/2;
        g.fill(0,0,canvasWidth,canvasHeight,0xaf000000);
        panel(g,x,y,w,h,PAPER,false);
        text(g,label,x+10,y+8,w-20,INK);
        if (dialog==Dialog.RANK) {
            drawRanks(g,x,y,w,h);
            return;
        }
        edit.render(g,mx,my,partial);
        if (dialog==Dialog.CRAFT) {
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
            scrollMark(g,x+w-9,y+62,100,fileScroll,files.size(),6);
        } else if (dialog==Dialog.IMPORT) {
            for(int i=0;i<6 && fileScroll+i<files.size();i++) {
                String id=files.get(i+fileScroll);
                button(g,id.startsWith("@")?"@"+tr("firework."+id.substring(1)):id,x+10,y+45+i*17,w-22,16,()->{edit.setValue(id);accept();});
            }
            scrollMark(g,x+w-9,y+45,100,fileScroll,files.size(),6);
            button(g,tr("editor.held"),x+10,y+149,w-20,16,this::importHeld);
        } else if (dialog==Dialog.COLOR) {
            for(int i=0;i<SWATCHES.length;i++) {
                int px=x+(w-240)/2+i*20,c=SWATCHES[i];
                panel(g,px,y+46,19,17,0xff000000|c,true);
                hit(px,y+46,19,17,()->edit.setValue(String.format(Locale.ROOT,"#%06X",c)));
            }
        }
        text(g,error,x+9,y+h-42,w-18,0xff991111);
        button(g,tr("editor.cancel"),x+9,y+h-26,(w-22)/2,19,this::dismiss);
        button(g,dialog==Dialog.REPLACE?tr("editor.overwrite"):tr("editor.ok"),x+w/2+2,y+h-26,(w-22)/2,19,this::accept);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        long now=System.nanoTime();
        if (playing) camera.time=(camera.time+(now-clock)*2e-8f)%duration();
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
        if (dialog==Dialog.CRAFT && quoteChanged()) {
            dismiss();
            info(tr("editor.rules_changed"));
        }
        hoverText=null;
        g.fill(0,0,canvasWidth,canvasHeight,0xff19191c);
        header(g);
        tree(g);
        properties(g);
        viewport(g);
        timeline(g);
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
        if (hoverText!=null) {
            int w=Math.min(canvasWidth-8,font.width(hoverText)+8);
            int x=Math.clamp(mx+5,4,canvasWidth-w-4);
            int y=my<22?my+14:my-17;
            g.fill(x,y,x+w,y+14,0xff131324);
            g.drawString(font,font.plainSubstrByWidth(hoverText,w-8),x+4,y+3,WHITE,false);
        }
        g.pose().popPose();
    }

    @Override public boolean mouseClicked(double x,double y,int key) {
        x/=uiScale; y/=uiScale;
        mx=(int)x; my=(int)y;
        if (dialog!=null && dialog!=Dialog.RANK && edit.mouseClicked(x,y,key)) return true;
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
        x/=uiScale; y/=uiScale;
        dx/=uiScale; dy/=uiScale;
        if (dialog!=null) return dialog==Dialog.RANK || edit.mouseDragged(x,y,key,dx,dy);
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
        x/=uiScale; y/=uiScale;
        int change=dy>0?-1:1;
        if (dialog==Dialog.CRAFT && cost!=null)
            costPage=Math.clamp(costPage+change,0,(cost.required(1).size()-1)/5);
        else if (dialog!=null) fileScroll=Math.clamp(fileScroll+change,0,Math.max(0,files.size()-6));
        else if (x<=left) treeScroll=Math.clamp(treeScroll+change,0,Math.max(0,session.rows().size()-treeLines()));
        else if (x>=right) propScroll=Math.clamp(propScroll+change,0,maxProp);
        else camera.zoom=Math.clamp(camera.zoom*(float)Math.pow(1.12,dy),.05f,8f);
        return true;
    }
    @Override public boolean charTyped(char c,int modifiers) {
        return dialog!=null && dialog!=Dialog.RANK && edit.charTyped(c,modifiers);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (dialog!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) dismiss();
            else if (dialog==Dialog.RANK) return true;
            else if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) accept();
            else edit.keyPressed(key,scan,modifiers);
            return true;
        }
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
