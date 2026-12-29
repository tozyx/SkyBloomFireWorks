package com.tozyx.skybloom.gameplay;

import com.tozyx.skybloom.engine.ShellDesign;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class ResearchTest {
    private static ShellDesign preset(String id) throws Exception {
        try (var in=ResearchTest.class.getResourceAsStream("/assets/skybloom/fireworks/"+id+".json")) {
            assertNotNull(in);
            return ShellDesign.parse(new String(in.readAllBytes(),StandardCharsets.UTF_8));
        }
    }

    @Test void willowNeedsBothShapeAndStar() throws Exception {
        assertEquals(Research.CANOPY.bit() | Research.WILLOW.bit(),Research.required(preset("golden_willow")));
    }

    @Test void hiddenParentStillCarriesChild() {
        var design=ShellDesign.parse("""
            {"version":1,"name":"child","layers":[
              {"shape":"canopy","star":"willow","hidden":true,"count":1,"speed":1,
               "colors":["#FF0000","#FF0000"],"child":{"at":1,"layers":[
                {"shape":"sphere","star":"bees","count":4,"speed":1,"colors":["#00FF00","#00FF00"]}
               ]}}
            ]}
            """);
        assertEquals(Research.SPLIT.bit() | Research.BEES.bit(),Research.required(design));
        var profile=new DesignProfile(design);
        assertEquals(1,profile.layers);
        assertEquals(1,profile.depth);
        assertFalse(profile.stars.contains(ShellDesign.Star.willow));
    }

    @Test void namesAndSeedsDoNotCreateNewDesigns() throws Exception {
        var d=preset("golden_willow");
        var renamed=new ShellDesign(d.version(),"renamed",42+d.seed(),d.layers(),d.flash(),d.launch(),
            d.launchSmoke(),d.burstSmoke(),d.casing());
        assertEquals(new DesignProfile(d).signature(),new DesignProfile(renamed).signature());
    }

    @Test void ranksUseOnlyEligibleAdvancements() {
        var rules=RankRules.DEFAULT;
        assertEquals(23,Progress.eligibleCount(-1L));
        assertEquals(0,Progress.eligibleCount(Progress.Goal.ROOT.bit() | Progress.Goal.SALVO.bit()
            | Progress.Goal.FESTIVAL.bit() | Progress.Goal.THOUSAND.bit()));
        assertEquals(3,Progress.eligibleCount(Progress.Goal.SALT.bit() | Progress.Goal.PALETTE.bit()
            | Progress.Goal.TABLE.bit()));
        for (int n=0;n<=23;n++)
            assertEquals(n<4?1:n<10?2:n<16?3:4,rules.rank(n));
        assertEquals(0,Research.earned(1));
        assertEquals(Research.ALL,Research.earned(4));
        for (int rank=2;rank<=4;rank++) {
            int mask=Research.earned(rank);
            assertEquals(rank,Research.minimumRank(mask));
            assertEquals(Research.earned(rank-1),mask & Research.earned(rank-1));
        }
    }

    @Test void grantsReduceOnlyTheMissingRequirements() {
        int design=Research.WILLOW.bit() | Research.CANOPY.bit() | Research.DOUBLE_HELIX.bit();
        assertEquals(4,Research.minimumRank(design));
        assertEquals(2,Research.minimumRank(design & ~Research.DOUBLE_HELIX.bit()));
        assertEquals(1,Research.minimumRank(design & ~(Research.earned(2) | Research.DOUBLE_HELIX.bit())));
    }

    @Test void thresholdsStayReachableAndOrdered() {
        var custom=new RankRules(2,5,8);
        assertEquals(3,custom.rank(5));
        assertEquals(2,custom.rank(4));
        assertEquals(4,custom.rank(8));
        assertThrows(IllegalArgumentException.class,()->new RankRules(0,2,3));
        assertThrows(IllegalArgumentException.class,()->new RankRules(4,4,10));
        assertThrows(IllegalArgumentException.class,()->new RankRules(19,20,23));
        assertThrows(IllegalArgumentException.class,()->new RankRules(8,21,23));
        assertThrows(IllegalArgumentException.class,()->new RankRules(4,10,24));
    }

    @Test void starterRecipesNeverNeedResearch() throws Exception {
        for (String name : java.util.List.of("red_peony","blue_ring","yellow_palm","green_cross","orange_fan","white_peony","purple_ring","cyan_cross")) {
            try (var in=getClass().getResourceAsStream("/data/skybloom/recipe/"+name+".json")) {
                assertNotNull(in);
                var recipe=com.google.gson.JsonParser.parseString(new String(in.readAllBytes(),StandardCharsets.UTF_8));
                var data=recipe.getAsJsonObject().getAsJsonObject("result").getAsJsonObject("components")
                    .getAsJsonObject("minecraft:custom_data");
                assertEquals(0,Research.required(ShellDesign.parse(data.get("design").getAsString())));
            }
        }
    }

    @Test void standardUsesAdvancementsUnlessDisabled() {
        var config=new GameplayConfig();
        assertTrue(config.research());
        config.enableResearch=false;
        assertFalse(config.research());
        config.enableResearch=true;
        config.mode="light";
        assertFalse(config.research());
        config.mode="expert";
        assertTrue(config.research());
        config.mode="free";
        assertFalse(config.research());
        assertFalse(config.table());
        assertEquals(0.0,config.cost());
    }
}
