var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');

// Petrolpark's Library captures local variables of JEI's constructor that JEI 15.75 no longer has,
// which stops JEI from loading. Empty that mixin; PetrolparkJeiPluginMixin registers its plugin instead.
function initializeCoreMod() {
    return {
        'RemovePetrolparkJeiConstructorHook': {
            'target': { 'type': 'CLASS', 'name': 'com.petrolpark.mixin.compat.jei.client.JustEnoughItemsClientMixin' },
            'transformer': function(classNode) {
                var iterator = classNode.methods.iterator();
                while (iterator.hasNext()) {
                    if (iterator.next().name.equals('inInit')) {
                        iterator.remove();
                        ASMAPI.log('INFO', '[Solace] Removed the outdated Petrolpark JEI constructor hook');
                    }
                }
                return classNode;
            }
        }
    };
}
