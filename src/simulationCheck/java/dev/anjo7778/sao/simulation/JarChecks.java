package dev.anjo7778.sao.simulation;

import java.nio.charset.StandardCharsets;
import java.util.zip.ZipFile;

public final class JarChecks {
    public static void main(String[] args) throws Exception {
        try (ZipFile jar = new ZipFile(args[0])) {
            var metadata = jar.getEntry("META-INF/neoforge.mods.toml");
            if (metadata == null) throw new AssertionError("Missing mod metadata");
            String toml;
            try (var stream = jar.getInputStream(metadata)) {
                toml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
            for (String token : new String[] { "modId=\"sao\"", "version=\"" + args[1] + "\"", "versionRange=\"[" + args[2] + ",)\"", "versionRange=\"[1.21.1]\"" }) {
                if (!toml.contains(token)) throw new AssertionError("Missing metadata: " + token);
            }
            if (toml.contains("${")) throw new AssertionError("Unexpanded metadata");
            for (String name : new String[] {"SaoMod", "simulation/FloorCatalog", "simulation/FloorProgress", "simulation/FloorContentCatalog", "world/FloorContentLoader", "world/SaoWorldData", "simulation/AdventurerMind", "simulation/WeaponMasteryTree", "network/MasteryNetwork", "client/WeaponMasteryScreen", "compat/EpicMasteryBridge", "client/AincradUi", "client/AincradInventoryScreen", "client/NpcDialogueScreen", "network/NpcDialogueNetwork"}) {
                if (jar.getEntry("dev/anjo7778/sao/" + name + ".class") == null) throw new AssertionError("Missing class: " + name);
            }
            if(jar.getEntry("data/sao/mastery/sword.properties")==null)throw new AssertionError("Missing sword mastery catalog");
            for(String name:new String[]{"compat/EpicNpcCombat","compat/EpicCityNpcPatch","world/NativeNpcCombat","client/EpicCityNpcRenderer","client/EpicNpcSkinRelief"}){
                if(jar.getEntry("dev/anjo7778/sao/"+name+".class")==null)throw new AssertionError("Missing native NPC integration: "+name);
            }
            for(var entry:java.util.Collections.list(jar.entries())){
                String name=entry.getName();
                if(name.matches(".*(?:DeepMineProbe|SupplyProbe|SwordComboProbe|MotionClientProbe|PartyReconProbe|ExpansionPersistenceProbe|ExpansionTravelProbe|EpicFightClientProbe|OnboardingClientProbe|NpcSkinClientProbe|WeaponMasteryClientProbe|UiGallery[^/]*)(?:\\$.*)?\\.class"))
                    throw new AssertionError("Privileged development fixture present in release JAR: "+name);
            }
        }
        System.out.println("PASS: mod JAR metadata, required classes and exclusion of all privileged probes and nested classes");
    }
}
