package dev.xhue.geyserCommandsYML.core;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandListsTest {

    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SAM = UUID.fromString("00000000-0000-0000-0000-000000000002");

    /** Stands in for LuckPerms: a fixed map of player to groups (inherited groups included, as LuckPerms reports). */
    private static GroupProvider fakeGroups(Map<UUID, Set<String>> groups) {
        return playerId -> groups.getOrDefault(playerId, Set.of());
    }

    private static Map<String, Object> yaml(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    private static CommandLists sample() {
        return CommandLists.fromMap(yaml(
                "bedrock-commands", List.of("spawn", "home"),
                "bedrock-commands-by-group", yaml(
                        "vip", List.of("fly", "nick"),
                        "default", List.of("kit"),
                        "staff", List.of("vanish"))), w -> { });
    }

    @Nested
    class Parsing {
        @Test
        void readsGlobalAndGroupLists() {
            CommandLists lists = sample();
            assertEquals(List.of("spawn", "home"), lists.global());
            assertEquals(List.of("default", "staff", "vip"), new ArrayList<>(lists.byGroup().keySet()));
            assertEquals(List.of("fly", "nick"), lists.byGroup().get("vip"));
            assertTrue(lists.hasGroupLists());
        }

        @Test
        void missingKeysGiveEmptyLists() {
            List<String> warnings = new ArrayList<>();
            CommandLists lists = CommandLists.fromMap(yaml(), warnings::add);
            assertEquals(List.of(), lists.global());
            assertFalse(lists.hasGroupLists());
            assertEquals(List.of(), warnings);
            assertEquals(CommandLists.EMPTY, CommandLists.fromMap(null, warnings::add));
        }

        @Test
        void groupNamesAreLowercasedAndMergedAcrossCase() {
            CommandLists lists = CommandLists.fromMap(yaml("bedrock-commands-by-group",
                    yaml("VIP", List.of("fly"), "vip", List.of("nick"))), w -> { });
            assertEquals(Map.of("vip", List.of("fly", "nick")), lists.byGroup());
        }

        @Test
        void invalidGroupNamesAndBadValuesAreReportedAndSkipped() {
            List<String> warnings = new ArrayList<>();
            CommandLists lists = CommandLists.fromMap(yaml(
                    "bedrock-commands", "spawn",
                    "bedrock-commands-by-group", yaml("bad.name", List.of("x"), "ok", "notalist")), warnings::add);
            assertEquals(List.of(), lists.global());
            assertFalse(lists.hasGroupLists());
            assertEquals(3, warnings.size(), warnings.toString());
        }

        @Test
        void sectionThatIsNotAMapIsReported() {
            List<String> warnings = new ArrayList<>();
            CommandLists lists = CommandLists.fromMap(yaml("bedrock-commands-by-group", List.of("vip")), warnings::add);
            assertFalse(lists.hasGroupLists());
            assertEquals(1, warnings.size());
        }

        @Test
        void scalarsInListsAreConvertedLikeBukkit() {
            CommandLists lists = CommandLists.fromMap(yaml("bedrock-commands", List.of("spawn", 123, true)), w -> { });
            assertEquals(List.of("spawn", "123", "true"), lists.global());
        }

        @Test
        void normalizeGroup() {
            assertEquals("vip", CommandLists.normalizeGroup(" VIP "));
            assertEquals("mod-2_x", CommandLists.normalizeGroup("Mod-2_X"));
            assertNull(CommandLists.normalizeGroup("a.b"));
            assertNull(CommandLists.normalizeGroup("a b"));
            assertNull(CommandLists.normalizeGroup(""));
            assertNull(CommandLists.normalizeGroup(null));
        }
    }

    @Nested
    class GroupMerge {
        @Test
        void playerGetsGlobalPlusInheritedGroupLists() {
            // Alex is in vip, which inherits default
            GroupProvider provider = fakeGroups(Map.of(ALEX, Set.of("vip", "default")));
            CommandLists.Selection selection = sample().select(ALEX, provider);
            assertEquals(List.of("spawn", "home", "kit", "fly", "nick"), selection.entries());
            assertEquals(List.of("default", "vip"), selection.groups());
        }

        @Test
        void playerWithoutListedGroupsGetsOnlyGlobal() {
            GroupProvider provider = fakeGroups(Map.of(SAM, Set.of("builder")));
            assertEquals(List.of("spawn", "home"), sample().entriesFor(SAM, provider));
            assertEquals(List.of(), sample().select(SAM, provider).groups());
        }

        @Test
        void groupNamesFromTheProviderAreMatchedIgnoringCase() {
            GroupProvider provider = fakeGroups(Map.of(ALEX, Set.of("Staff")));
            assertEquals(List.of("spawn", "home", "vanish"), sample().entriesFor(ALEX, provider));
        }

        @Test
        void providerIsNotCalledWhenThereAreNoGroupLists() {
            AtomicInteger calls = new AtomicInteger();
            GroupProvider counting = playerId -> {
                calls.incrementAndGet();
                return Set.of("vip");
            };
            CommandLists lists = CommandLists.of(List.of("spawn"), Map.of());
            assertEquals(List.of("spawn"), lists.entriesFor(ALEX, counting));
            assertEquals(0, calls.get());
        }

        @Test
        void noProviderMeansGlobalOnly() {
            assertEquals(List.of("spawn", "home"), sample().entriesFor(ALEX, GroupProvider.NONE));
            assertEquals(List.of("spawn", "home"), sample().entriesFor(ALEX, null));
        }

        @Test
        void failingProviderFallsBackToGlobal() {
            GroupProvider broken = playerId -> {
                throw new IllegalStateException("LuckPerms not loaded");
            };
            GroupProvider missingClass = playerId -> {
                throw new NoClassDefFoundError("net/luckperms/api/LuckPerms");
            };
            assertEquals(List.of("spawn", "home"), sample().entriesFor(ALEX, broken));
            assertEquals(List.of("spawn", "home"), sample().entriesFor(ALEX, missingClass));
        }

        @Test
        void ymlModeKeepsGroupEntriesOnlyWhenPermitted() {
            GroupProvider provider = fakeGroups(Map.of(ALEX, Set.of("vip")));
            List<String> entries = sample().entriesFor(ALEX, provider);
            // The server sent "fly" but not "nick", so Alex lacks nick's permission
            Set<String> sent = new LinkedHashSet<>(List.of("spawn", "home", "fly", "warp", "minecraft:help"));
            TabCompleteFilter.Result result = TabCompleteFilter.apply(TabCompleteFilter.Mode.YML, sent, entries, List.of());
            assertEquals(List.of("fly", "home", "spawn"), result.kept());
            assertEquals(List.of("nick"), result.unmatchedYml());
        }

        @Test
        void allModeTreatsGroupEntriesLikeYmlEntries() {
            GroupProvider provider = fakeGroups(Map.of(ALEX, Set.of("vip")));
            List<String> entries = sample().entriesFor(ALEX, provider);
            Set<String> sent = new LinkedHashSet<>(List.of("spawn", "fly", "essentials:fly", "me"));
            // "fly" is ignored, but the vip list names it, so it stays
            TabCompleteFilter.Result result = TabCompleteFilter.apply(TabCompleteFilter.Mode.ALL, sent, entries,
                    List.of("fly", "me"));
            assertEquals(List.of("fly", "spawn"), result.kept());
        }

        @Test
        void otherPlayersAreNotAffected() {
            GroupProvider provider = fakeGroups(Map.of(ALEX, Set.of("staff")));
            assertEquals(List.of("spawn", "home", "vanish"), sample().entriesFor(ALEX, provider));
            assertEquals(List.of("spawn", "home"), sample().entriesFor(SAM, provider));
        }
    }

    @Nested
    class Edits {
        @Test
        void addSkipsEntriesThatNormalizeTheSame() {
            assertEquals(Optional.empty(), CommandLists.withAdded(List.of("/Spawn"), "spawn"));
            assertEquals(Optional.of(List.of("/Spawn", "home")), CommandLists.withAdded(List.of("/Spawn"), "home"));
        }

        @Test
        void addWritesWorldEditLabelsSoTheyReadBack() {
            List<String> added = CommandLists.withAdded(List.of(), "/wand").orElseThrow();
            assertEquals(List.of("//wand"), added);
            assertEquals("/wand", TabCompleteFilter.normalize(added.get(0)));
        }

        @Test
        void removeDropsEverySpelling() {
            assertEquals(Optional.of(List.of("home")),
                    CommandLists.withRemoved(List.of("spawn", "/spawn", " Spawn ", "home"), "spawn"));
            assertEquals(Optional.empty(), CommandLists.withRemoved(List.of("home"), "spawn"));
        }

        @Test
        void withGroupReplacesOrRemovesAGroup() {
            CommandLists lists = sample().withGroup("VIP", List.of("fly"));
            assertEquals(List.of("fly"), lists.byGroup().get("vip"));
            assertFalse(lists.withGroup("vip", List.of()).byGroup().containsKey("vip"));
            assertThrows(IllegalArgumentException.class, () -> lists.withGroup("a.b", List.of("x")));
        }

        @Test
        void listsAreImmutable() {
            CommandLists lists = sample();
            assertThrows(UnsupportedOperationException.class, () -> lists.global().add("x"));
            assertThrows(UnsupportedOperationException.class, () -> lists.byGroup().put("x", List.of()));
        }
    }
}
