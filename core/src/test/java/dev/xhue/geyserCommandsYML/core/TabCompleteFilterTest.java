package dev.xhue.geyserCommandsYML.core;

import dev.xhue.geyserCommandsYML.core.TabCompleteFilter.Mode;
import dev.xhue.geyserCommandsYML.core.TabCompleteFilter.Result;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabCompleteFilterTest {

    private static Set<String> set(String... labels) {
        return new LinkedHashSet<>(List.of(labels));
    }

    @Nested
    class Normalize {
        @Test
        void stripsOneLeadingSlash() {
            assertEquals("spawn", TabCompleteFilter.normalize("/spawn"));
            assertEquals("spawn", TabCompleteFilter.normalize("spawn"));
        }

        @Test
        void keepsSecondSlashForWorldEditStyleLabels() {
            assertEquals("/wand", TabCompleteFilter.normalize("//wand"));
        }

        @Test
        void trimsAndLowercases() {
            assertEquals("spawn", TabCompleteFilter.normalize("  /Spawn  "));
            assertEquals("spawn", TabCompleteFilter.normalize("/ SPAWN"));
        }

        @Test
        void blankEntriesBecomeNull() {
            assertNull(TabCompleteFilter.normalize(null));
            assertNull(TabCompleteFilter.normalize(""));
            assertNull(TabCompleteFilter.normalize("   "));
            assertNull(TabCompleteFilter.normalize("/"));
            assertNull(TabCompleteFilter.normalize(" / "));
        }

        @Test
        void normalizeAllDedupesSortsAndDropsBlanks() {
            assertEquals(List.of("home", "spawn"),
                    TabCompleteFilter.normalizeAll(List.of("/spawn", "spawn", "SPAWN", " home", "", "/")));
            assertEquals(List.of(), TabCompleteFilter.normalizeAll(null));
        }

        @Test
        void toYmlEntryRoundTrips() {
            for (String key : List.of("spawn", "/wand", "essentials:home")) {
                assertEquals(key, TabCompleteFilter.normalize(TabCompleteFilter.toYmlEntry(key)));
            }
            assertEquals("//wand", TabCompleteFilter.toYmlEntry("/wand"));
            assertEquals("spawn", TabCompleteFilter.toYmlEntry("spawn"));
        }
    }

    @Nested
    class ModeParsing {
        @Test
        void parsesKnownValuesIgnoringCaseAndWhitespace() {
            assertEquals(Optional.of(Mode.YML), Mode.parse("yml"));
            assertEquals(Optional.of(Mode.ALL), Mode.parse(" ALL "));
            assertEquals(Optional.of(Mode.OFF), Mode.parse("Off"));
        }

        @Test
        void unknownValuesAreEmpty() {
            assertEquals(Optional.empty(), Mode.parse("everything"));
            assertEquals(Optional.empty(), Mode.parse(""));
            assertEquals(Optional.empty(), Mode.parse(null));
        }
    }

    @Nested
    class YmlMode {
        @Test
        void unregisteredYmlEntriesAreDropped() {
            Result result = TabCompleteFilter.compute(Mode.YML,
                    set("spawn", "help", "home"), List.of("spawn", "etc", "shop"), List.of());
            assertEquals(List.of("spawn"), result.kept());
            assertEquals(List.of("etc", "shop"), result.unmatchedYml());
            assertEquals(List.of("help", "home"), result.removed());
        }

        @Test
        void entriesTheServerDidNotPermitAreNeverKept() {
            // The server only sends labels the player may use. "shop" is missing, so the player lacks its permission.
            Result result = TabCompleteFilter.compute(Mode.YML,
                    set("spawn", "home"), List.of("spawn", "home", "shop"), List.of());
            assertEquals(List.of("home", "spawn"), result.kept());
            assertEquals(List.of("shop"), result.unmatchedYml());
        }

        @Test
        void matchingIgnoresCaseAndKeepsTheServerSpelling() {
            Result result = TabCompleteFilter.compute(Mode.YML,
                    set("spawn", "Warp", "home"), List.of("SPAWN", "/warp", " Home "), List.of());
            assertEquals(List.of("home", "spawn", "Warp"), result.kept());
            assertEquals(List.of(), result.unmatchedYml());
        }

        @Test
        void duplicatesInYmlAreCollapsedAndResultIsSorted() {
            Result result = TabCompleteFilter.compute(Mode.YML,
                    set("warp", "spawn", "home"), List.of("/spawn", "spawn", "Spawn", "warp", "home"), List.of());
            assertEquals(List.of("home", "spawn", "warp"), result.kept());
        }

        @Test
        void namespacedEntryIsKeptOnlyIfListed() {
            Result result = TabCompleteFilter.compute(Mode.YML,
                    set("spawn", "essentials:spawn", "/wand", "worldedit:/wand"), List.of("spawn", "//wand"), List.of());
            assertEquals(List.of("/wand", "spawn"), result.kept());
        }

        @Test
        void applyOnlyRemovesAndNeverAdds() {
            Set<String> commands = set("help", "spawn", "home", "minecraft:help");
            Result result = TabCompleteFilter.apply(Mode.YML, commands, List.of("spawn", "etc", "help"), List.of());
            assertEquals(set("help", "spawn"), commands);
            assertEquals(List.of("help", "spawn"), result.kept());
            assertFalse(commands.contains("etc"));
        }
    }

    @Nested
    class AllMode {
        @Test
        void namespacedDuplicatesAreRemoved() {
            Result result = TabCompleteFilter.compute(Mode.ALL,
                    set("spawn", "essentials:spawn", "tell", "minecraft:tell", "/wand", "worldedit:/wand", "onlyns:thing"),
                    List.of(), List.of());
            // onlyns:thing stays because there is no plain "thing"
            assertEquals(List.of("/wand", "onlyns:thing", "spawn", "tell"), result.kept());
            assertEquals(List.of("essentials:spawn", "minecraft:tell", "worldedit:/wand"), result.removed());
        }

        @Test
        void namespacedDuplicateCheckIgnoresCase() {
            Result result = TabCompleteFilter.compute(Mode.ALL, set("Spawn", "Essentials:spawn"), List.of(), List.of());
            assertEquals(List.of("Spawn"), result.kept());
        }

        @Test
        void ignoreListIsApplied() {
            Result result = TabCompleteFilter.compute(Mode.ALL,
                    set("spawn", "me", "trigger", "plugins"), List.of(), List.of("/me", " Trigger"));
            assertEquals(List.of("plugins", "spawn"), result.kept());
        }

        @Test
        void listedYmlEntriesWinOverIgnoreAndDedupe() {
            Result result = TabCompleteFilter.compute(Mode.ALL,
                    set("spawn", "essentials:spawn", "me"), List.of("essentials:spawn", "me"), List.of("me"));
            assertEquals(List.of("essentials:spawn", "me", "spawn"), result.kept());
        }

        @Test
        void neverAddsLabelsOutsideThePermittedList() {
            Result result = TabCompleteFilter.compute(Mode.ALL, set("spawn"), List.of("shop", "etc"), List.of());
            assertEquals(List.of("spawn"), result.kept());
            assertEquals(List.of("etc", "shop"), result.unmatchedYml());
        }

        @Test
        void caseVariantsOfOneLabelAreDeduplicated() {
            Set<String> commands = set("spawn", "SPAWN", "home");
            Result result = TabCompleteFilter.apply(Mode.ALL, commands, List.of(), List.of());
            assertEquals(List.of("home", "spawn"), result.kept());
            assertEquals(set("spawn", "home"), commands);
        }
    }

    @Nested
    class EmptyInput {
        @Test
        void emptyPermittedListGivesEmptyResult() {
            for (Mode mode : List.of(Mode.YML, Mode.ALL)) {
                Result result = TabCompleteFilter.compute(mode, set(), List.of("spawn"), List.of("me"));
                assertEquals(List.of(), result.kept(), mode.name());
                assertEquals(List.of("spawn"), result.unmatchedYml(), mode.name());
            }
        }

        @Test
        void emptyYmlInYmlModeRemovesEverything() {
            Set<String> commands = set("spawn", "home");
            Result result = TabCompleteFilter.apply(Mode.YML, commands, List.of(), List.of());
            assertEquals(List.of(), result.kept());
            assertTrue(commands.isEmpty());
        }

        @Test
        void nullCollectionsAreTreatedAsEmpty() {
            Result result = TabCompleteFilter.compute(Mode.ALL, null, null, null);
            assertEquals(List.of(), result.kept());
            assertEquals(List.of(), result.removed());
            assertEquals(List.of(), result.unmatchedYml());
        }
    }

    @Nested
    class OffMode {
        @Test
        void leavesTheInputUntouched() {
            Set<String> commands = set("zeta", "essentials:spawn", "spawn", "Alpha", "me");
            List<String> before = new ArrayList<>(commands);

            Result result = TabCompleteFilter.apply(Mode.OFF, commands, List.of("spawn"), List.of("me"));

            assertEquals(before, new ArrayList<>(commands));
            assertEquals(before, result.kept());
            assertEquals(List.of(), result.removed());
            assertEquals(List.of(), result.unmatchedYml());
        }

        @Test
        void worksOnUnmodifiableCollections() {
            Collection<String> commands = List.of("spawn", "home");
            Result result = TabCompleteFilter.apply(Mode.OFF, commands, List.of(), List.of());
            assertEquals(List.of("spawn", "home"), result.kept());
        }
    }
}
