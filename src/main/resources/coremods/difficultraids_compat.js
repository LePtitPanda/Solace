var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
var Opcodes = Java.type('org.objectweb.asm.Opcodes');

var PILLAGE_TYPES = 'com/izofar/takesapillage/init/ModEntityTypes';
var FORGE_REGISTRY_OBJECT = 'net/minecraftforge/registries/RegistryObject';
var OLD_FOES_ENTRY = 'com/faboslav/friendsandfoes/common/init/registry/RegistryEntry';
var NEW_FOES_ENTRY = 'com/faboslav/friendsandfoes/common/registry/RegistryEntry';

// Difficult Raids 2.0-beta22 was built against older raider mods:
// - It Takes a Pillage 1.1.0 stores its entity types as Holder instead of RegistryObject.
// - Friends and Foes 5 moved RegistryEntry to another package.
function patchRaiderTypes(classNode) {
    var count = 0;
    classNode.methods.forEach(function(method) {
        var iterator = method.instructions.iterator();
        while (iterator.hasNext()) {
            var insn = iterator.next();
            if (insn.getOpcode() == Opcodes.GETSTATIC && insn.owner.equals(PILLAGE_TYPES)) {
                var getter = insn.getNext();
                if (getter.getOpcode() != Opcodes.INVOKEVIRTUAL || !getter.owner.equals(FORGE_REGISTRY_OBJECT)) {
                    continue;
                }
                insn.desc = 'Lnet/minecraft/core/Holder;';
                getter.setOpcode(Opcodes.INVOKEINTERFACE);
                getter.owner = 'net/minecraft/core/Holder';
                getter.name = ASMAPI.mapMethod('m_203334_'); // Holder.value
                getter.itf = true;
                count++;
            } else if (insn.getOpcode() == Opcodes.GETSTATIC && insn.desc.equals('L' + OLD_FOES_ENTRY + ';')) {
                insn.desc = 'L' + NEW_FOES_ENTRY + ';';
                count++;
            } else if (insn.getOpcode() == Opcodes.INVOKEINTERFACE && insn.owner.equals(OLD_FOES_ENTRY)) {
                insn.owner = NEW_FOES_ENTRY;
            }
        }
    });
    ASMAPI.log('INFO', '[Solace] Updated ' + count + ' Difficult Raids raider references in ' + classNode.name);
    return classNode;
}

function initializeCoreMod() {
    return {
        'PatchDifficultRaidsUtil': {
            'target': { 'type': 'CLASS', 'name': 'com.calculusmaster.difficultraids.util.DifficultRaidsUtil' },
            'transformer': patchRaiderTypes
        },
        'PatchDifficultRaidsEnemyRegistry': {
            'target': { 'type': 'CLASS', 'name': 'com.calculusmaster.difficultraids.raids.RaidEnemyRegistry' },
            'transformer': patchRaiderTypes
        }
    };
}
