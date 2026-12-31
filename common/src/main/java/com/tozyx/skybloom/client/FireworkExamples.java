package com.tozyx.skybloom.client;

import com.tozyx.skybloom.crafting.FlameColor;
import com.tozyx.skybloom.engine.ShellDesign;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Lightweight descriptors shared by the guide and optional recipe viewers. */
public final class FireworkExamples {
    private FireworkExamples() {}
    public static final List<Example> ALL = examples();

    private static List<Example> examples() {
        var list=new ArrayList<Example>();
        for (var color:FlameColor.values()) {
            String rgb=switch (color) {
                case RED -> "#FF3434";
                case ORANGE -> "#FF8822";
                case YELLOW -> "#FFDF22";
                case GREEN -> "#42EE55";
                case CYAN -> "#26E4EE";
                case BLUE -> "#3885F5";
                case PURPLE -> "#AC45F0";
                case WHITE -> "#FFFFFF";
            };
            String key=color.name().toLowerCase(Locale.ROOT);
            add(list,true,key,"plain",rgb,rgb,7);
        }
        add(list,false,"gold","willow","#FFDF22","#FFC040",12);
        add(list,false,"silver","willow","#FFFFFF","#EEEEFF",12);
        for (String effect:List.of("twinkle","crackle","bees","plain","colorShift")) {
            String key=switch (effect) { case "plain" -> "trail"; case "colorShift" -> "shift"; default -> effect; };
            add(list,false,key,effect,"#FF3434",key.equals("shift")?"#3885F5":"#FF5050",key.equals("trail")?20:7);
        }
        add(list,false,"flight","plain","#FF3434","#FF5050",7);
        return List.copyOf(list);
    }

    private static void add(List<Example> list,boolean flame,String key,String star,String first,String last,int trail) {
        list.add(new Example(flame,key,star,first,last,trail));
    }

    public record Example(boolean flame,String key,String star,String first,String last,int trail) {
        public Component title() {
            return switch (key) {
                case "gold","silver","shift" -> Component.translatable("recipe.skybloom."+key);
                default -> Component.translatable("gui.skybloom.material."+key);
            };
        }

        public ShellDesign design() {
            var title=title();
            var design=ShellDesign.parse("""
                {"version":1,"name":"%s","launch":{"path":"%s"},"layers":[{"shape":"sphere","count":96,"colors":["%s","%s"],
                 "speed":1.5,"life":48,"trail":%d,"star":"%s"}]}
                """.formatted(key,key.equals("flight")?"spiral":"straight",first,last,trail,star));
            return new ShellDesign(design.version(),title.getString(),design.seed(),design.layers(),
                design.flash(),design.launch(),design.launchSmoke(),design.burstSmoke(),design.casing(),design.paper());
        }
    }
}
