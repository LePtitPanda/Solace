package com.solace.compat.performance;

import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Gives other mods' merged mixin handlers a leading {@code if (gate) return;} once every mixin has been applied
 * to their target class. Mixin does not let a mixin target another mixin's merged handler, so this runs as a
 * transformer extension. Only void callback handlers are guarded; each rule is version-gated by its switch.
 *
 * <ul>
 *   <li>FancyMenu 3.9.6 injects into every PoseStack push/pop/translate/scale/mulPose to track a GUI "active"
 *   translation, scale and rotation (allocating state objects and writing ThreadLocals). Only its menus read
 *   those values, but the hooks also run for every entity model part drawn in the world: 4% of the render
 *   thread in the starter village. Skipped while the level is drawn; GUI rendering keeps the tracking.</li>
 *   <li>Goety 2.5.43.1's {@code shouldEntityAppearGlowing} handler (2.4%): skipped while
 *   {@link GoetyGlowGate#idle()} says it cannot make anything glow.</li>
 *   <li>Hands-on Delight 1.5.0's block-entity render hook (1.3%): skipped for block entities whose class can
 *   never be one of its stations ({@link HandsOnStationGate}).</li>
 * </ul>
 */
public final class WorldRenderHandlerGuardExtension implements IExtension {
    private record Rule(String owner, Predicate<MethodNode> handler, BooleanSupplier enabled, Supplier<InsnList> gate) { }

    private static Supplier<InsnList> gate(AbstractInsnNode... insns) {
        return () -> {
            InsnList list = new InsnList();
            for (AbstractInsnNode insn : insns) list.add(insn.clone(null));
            return list;
        };
    }

    private static final List<Rule> RULES = List.of(
            new Rule("com/mojang/blaze3d/vertex/PoseStack",
                    m -> m.name.contains("$after_") && m.name.endsWith("_FancyMenu"),
                    ClientPerformancePatches::fancyMenuWorldPoseSkip,
                    gate(new FieldInsnNode(Opcodes.GETSTATIC, "com/solace/client/performance/WorldRenderState", "inLevel", "Z"))),
            new Rule("net/minecraft/client/Minecraft",
                    m -> m.name.endsWith("$goety$shouldEntityAppearGlowing"),
                    ClientPerformancePatches::goetyGlowGate,
                    gate(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/solace/compat/performance/GoetyGlowGate", "idle", "()Z", false))),
            // handler(BlockEntity, float, PoseStack, MultiBufferSource, CallbackInfo) on the dispatcher: local 1 is the block entity
            new Rule("net/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher",
                    m -> m.name.endsWith("$handson$drawnByScene")
                            && m.desc.startsWith("(Lnet/minecraft/world/level/block/entity/BlockEntity;"),
                    ClientPerformancePatches::handsOnStationGate,
                    gate(new VarInsnNode(Opcodes.ALOAD, 1),
                            new MethodInsnNode(Opcodes.INVOKESTATIC, "com/solace/compat/performance/HandsOnStationGate", "skip",
                                    "(Lnet/minecraft/world/level/block/entity/BlockEntity;)Z", false))));

    @Override public boolean checkActive(MixinEnvironment environment) { return true; }

    @Override public void preApply(ITargetClassContext context) { }

    @Override
    public void postApply(ITargetClassContext context) {
        ClassNode target = context.getClassNode();
        for (Rule rule : RULES) {
            if (!rule.owner.equals(target.name) || !rule.enabled.getAsBoolean()) continue;
            int guarded = 0;
            for (MethodNode method : target.methods) {
                if (!rule.handler.test(method) || Type.getReturnType(method.desc) != Type.VOID_TYPE) continue;
                LabelNode run = new LabelNode();
                InsnList guard = new InsnList();
                guard.add(rule.gate.get());
                guard.add(new JumpInsnNode(Opcodes.IFEQ, run));
                guard.add(new InsnNode(Opcodes.RETURN));
                guard.add(run);
                method.instructions.insert(guard);
                guarded++;
            }
            LogManager.getLogger("Solace/ClientPerformance").info("Guarded {} merged handler(s) in {}", guarded, target.name);
        }
    }

    @Override public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) { }
}
