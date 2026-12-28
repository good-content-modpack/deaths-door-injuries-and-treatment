package com.goodcontent.deathsdoor.compat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

import java.math.BigInteger;
import java.util.List;
import java.util.Set;

/** Client-class-free structural admission. A matching shape is not native verification of a release. */
public final class MantleRendererContract {
    public static final String OWNER = "slimeknights/mantle/client/ExtraHeartRenderHandler";
    public static final String ENTRY = "renderHealthbar";
    public static final String PRE = "net/minecraftforge/client/event/RenderGuiOverlayEvent$Pre";
    public static final String DESCRIPTOR = "(L" + PRE + ";)V";
    private static final String PLAYER = "net/minecraft/world/entity/player/Player";
    private static final int CAMERA = 1, HEALTH_FLOAT = 2, HEALTH = 4, DISPLAY = 8,
            ABS_FLOAT = 16, ABS = 32, CHANGED = 128, SELF = 256, EVENT = 512,
            TWENTY = 1024, OVERFLOW_HEALTH = 2048, TRUE = 4096, MAXIMUM_ATTR = 8192,
            MAXIMUM_DOUBLE = 16384, MAXIMUM_ROUNDED = 32768, HISTORY_MAX = 65536, RENDER_MAX = 131072;
    private MantleRendererContract() {}

    public static void validateVersion(String version) {
        check(version != null && version.matches("1\\.11\\.[0-9]+"), "stable Mantle 1.11.<patch> required: " + version);
        check(new BigInteger(version.substring(5)).compareTo(BigInteger.valueOf(104)) >= 0,
                "Mantle patch must be at least 104: " + version);
    }

    public static void validate(ClassNode type) {
        check(type != null, "installed Mantle renderer missing");
        check(type.name.equals(OWNER), "renderer class identity");
        for (String name : new String[]{"lastHealth", "displayHealth", "healthBlinkTime"}) {
            List<FieldNode> fields = type.fields.stream().filter(f -> f.name.equals(name)).toList();
            check(fields.size() == 1, "unique history field " + name);
            FieldNode field = fields.get(0);
            check(field.desc.equals(name.equals("healthBlinkTime") ? "J" : "I")
                    && (field.access & Opcodes.ACC_PRIVATE) != 0 && (field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == 0,
                    "private mutable instance history field type " + name);
        }
        List<MethodNode> entries = type.methods.stream().filter(m -> m.name.equals(ENTRY)
                && m.desc.equals(DESCRIPTOR)).toList();
        check(entries.size() == 1 && (entries.get(0).access & Opcodes.ACC_STATIC) == 0 && (entries.get(0).access & Opcodes.ACC_PUBLIC) != 0, "renderer entry point " + DESCRIPTOR);
        MethodNode method = entries.get(0);
        Frame<Origin>[] frames;
        List<List<Integer>> successors = new java.util.ArrayList<>();
        for (int i = 0; i < method.instructions.size(); i++) successors.add(new java.util.ArrayList<>());
        try {
            frames = new Analyzer<>(new Flow()) {
                @Override protected void newControlFlowEdge(int source, int target) { successors.get(source).add(target); }
                @Override protected boolean newControlFlowExceptionEdge(int source, int target) {
                    successors.get(source).add(target); return true;
                }
            }.analyze(type.name, method);
        } catch (AnalyzerException | RuntimeException e) { throw failure("analyzable health flow", e); }
        int reads = 0, absorptionReads = 0, ordinary = 0, damaged = 0, absorptionDraws = 0, overflowDraws = 0;
        boolean remembers = false, unknownDrawer = false, badDamage = false;
        Set<Integer> draws = new java.util.HashSet<>(), cancels = new java.util.HashSet<>();
        Set<String> history = Set.of("lastHealth", "displayHealth", "healthBlinkTime");
        Set<String> historyReads = new java.util.HashSet<>();
        for (int i = 0; i < method.instructions.size(); i++) {
            AbstractInsnNode node = method.instructions.get(i);
            Frame<Origin> frame = frames[i];
            if (frame == null) continue;
            if (node instanceof FieldInsnNode field && field.owner.equals(OWNER) && history.contains(field.name)) {
                if (field.getOpcode() == Opcodes.GETFIELD) {
                    check(top(frame).tags == SELF, "history read must use entry renderer instance");
                    historyReads.add(field.name);
                }
                if (field.getOpcode() == Opcodes.PUTFIELD) {
                    check(frame.getStack(frame.getStackSize() - 2).tags == SELF, "history write must use entry renderer instance");
                    if (field.name.equals("lastHealth")) remembers |= top(frame).tags == HEALTH;
                }
            }
            if (!(node instanceof MethodInsnNode call)) continue;
            if (healthRead(call)) {
                reads++;
                check(top(frame).tags == CAMERA, "health receiver must originate from the camera");
                check(executable(call.getNext()) instanceof MethodInsnNode ceil && ceil(ceil), "health must use float ceil");
            }
            if (absorptionRead(call)) {
                absorptionReads++;
                check(top(frame).tags == CAMERA, "absorption receiver must originate from the camera");
            }
            if (call.owner.equals(OWNER) && (call.name.equals("renderHearts") || call.name.equals("renderHeartsWithDamage"))) {
                check(call.desc.equals("(Lnet/minecraft/client/gui/GuiGraphics;IIIII)V"), "heart drawer argument contract");
                int count = frame.getStack(frame.getStackSize() - 2).tags;
                if (call.name.equals("renderHeartsWithDamage")) {
                    badDamage |= count != HEALTH;
                    check(top(frame).tags == DISPLAY, "remembered-health drawing flow");
                    damaged++;
                } else if (count == HEALTH) ordinary++;
                else if (count == ABS) absorptionDraws++;
                else if (count == OVERFLOW_HEALTH) overflowDraws++;
                else unknownDrawer = true;
                draws.add(i);
            }
            if (call.owner.equals(OWNER) && call.name.equals("renderHeartRow")) draws.add(i);
            if (call.owner.equals(PRE) && call.name.equals("setCanceled") && call.desc.equals("(Z)V")) {
                check(frame.getStack(frame.getStackSize() - 2).tags == EVENT && top(frame).tags == TRUE,
                        "native overlay cancellation must be true on the entry event");
                cancels.add(i);
            }
        }
        check(reads == 1, "exactly one native Player health read (found " + reads + ")");
        check(remembers, "rounded health must update lastHealth");
        check(historyReads.containsAll(history), "history must remain renderer-owned");
        check(ordinary == 1 && damaged == 1 && overflowDraws == 1 && !badDamage, "current health must reach both ordinary/damage drawers and native overflow");
        check(absorptionReads == 1 && absorptionDraws == 1, "independent absorption read/drawing flow");
        check(!unknownDrawer, "unrecognized heart drawing count");
        check(!cancels.isEmpty(), "Forge overlay cancellation after native drawing");
        // Search from admitted draws, stopping only when the original event has been canceled.
        var pending = new java.util.ArrayDeque<>(draws);
        Set<Integer> visited = new java.util.HashSet<>();
        while (!pending.isEmpty()) {
            int i = pending.removeFirst();
            if (!visited.add(i) || cancels.contains(i)) continue;
            check(method.instructions.get(i).getOpcode() != Opcodes.RETURN, "Forge overlay cancellation on every native drawing exit");
            pending.addAll(successors.get(i));
        }
    }

    private static boolean named(MethodInsnNode m, String official, String srg) { return m.name.equals(official) || m.name.equals(srg); }
    private static boolean healthRead(MethodInsnNode m) { return m.owner.equals(PLAYER) && named(m, "getHealth", "m_21223_") && m.desc.equals("()F"); }
    private static boolean absorptionRead(MethodInsnNode m) { return m.owner.equals(PLAYER) && named(m, "getAbsorptionAmount", "m_6103_") && m.desc.equals("()F"); }
    private static boolean ceil(MethodInsnNode m) { return m.owner.equals("net/minecraft/util/Mth") && named(m, "ceil", "m_14167_") && m.desc.equals("(F)I"); }
    private static AbstractInsnNode executable(AbstractInsnNode n) { while (n != null && n.getOpcode() <= Opcodes.NOP) n = n.getNext(); return n; }
    private static Origin top(Frame<Origin> f) { return f.getStack(f.getStackSize() - 1); }
    private static void check(boolean pass, String clause) { if (!pass) throw failure(clause, null); }
    public static IllegalStateException failure(String clause, Throwable cause) {
        return new IllegalStateException("Death's Door: Injuries & Treatment / Mantle compatibility: " + clause
                + "; renderer compatibility review required. Use a supported Mantle release; the fix will not be silently disabled.", cause);
    }

    private record Origin(BasicValue basic, int tags) implements Value {
        @Override public int getSize() { return basic.getSize(); }
    }

    /** Preserve provenance through copies, control flow and arithmetic, never local-variable indices. */
    private static final class Flow extends Interpreter<Origin> {
        private final BasicInterpreter basic = new BasicInterpreter();
        Flow() { super(Opcodes.ASM9); }
        private Origin wrap(BasicValue value, int tags) { return value == null ? null : new Origin(value, tags); }
        @Override public Origin newValue(Type type) { return wrap(basic.newValue(type), 0); }
        @Override public Origin newParameterValue(boolean instance, int local, Type type) {
            return wrap(basic.newValue(type), instance && local == 0 ? SELF : local == 1 ? EVENT : 0);
        }
        @Override public Origin newOperation(AbstractInsnNode insn) throws AnalyzerException {
            int tags = insn.getOpcode() == Opcodes.ICONST_1 ? TRUE :
                    insn instanceof IntInsnNode i && i.operand == 20 ? TWENTY :
                    insn instanceof FieldInsnNode f && f.owner.equals("net/minecraft/world/entity/ai/attributes/Attributes")
                            && (f.name.equals("MAX_HEALTH") || f.name.equals("f_22276_")) ? MAXIMUM_ATTR : 0;
            return wrap(basic.newOperation(insn), tags);
        }
        private static int changed(int tags) { return tags == 0 ? 0 : CHANGED; }
        @Override public Origin copyOperation(AbstractInsnNode insn, Origin v) throws AnalyzerException { return wrap(basic.copyOperation(insn, v.basic), v.tags); }
        @Override public Origin unaryOperation(AbstractInsnNode insn, Origin v) throws AnalyzerException {
            int tags = v.tags;
            if (insn instanceof FieldInsnNode f) tags = f.owner.equals(OWNER) && f.name.equals("displayHealth") && tags == SELF ? DISPLAY : 0;
            else if (insn.getOpcode() != Opcodes.CHECKCAST) tags = changed(tags);
            return wrap(basic.unaryOperation(insn, v.basic), tags);
        }
        @Override public Origin binaryOperation(AbstractInsnNode insn, Origin a, Origin b) throws AnalyzerException {
            int tags = insn.getOpcode() == Opcodes.ISUB && a.tags == RENDER_MAX && b.tags == TWENTY
                    ? OVERFLOW_HEALTH : changed(a.tags | b.tags);
            return wrap(basic.binaryOperation(insn, a.basic, b.basic), tags);
        }
        @Override public Origin ternaryOperation(AbstractInsnNode insn, Origin a, Origin b, Origin c) throws AnalyzerException { return wrap(basic.ternaryOperation(insn, a.basic, b.basic, c.basic), changed(a.tags | b.tags | c.tags)); }
        @Override public Origin naryOperation(AbstractInsnNode insn, List<? extends Origin> args) throws AnalyzerException {
            int tags = args.stream().mapToInt(Origin::tags).reduce(0, (a,b) -> a | b);
            if (insn instanceof MethodInsnNode call) {
                if (call.owner.equals("net/minecraft/client/Minecraft") && named(call, "getCameraEntity", "m_91288_")) tags = CAMERA;
                else if (healthRead(call)) tags = HEALTH_FLOAT;
                else if (absorptionRead(call)) tags = ABS_FLOAT;
                else if (call.owner.equals(PLAYER) && named(call, "getAttributeValue", "m_21133_")
                        && call.desc.equals("(Lnet/minecraft/world/entity/ai/attributes/Attribute;)D")
                        && args.get(0).tags() == CAMERA && args.get(1).tags() == MAXIMUM_ATTR) tags = MAXIMUM_DOUBLE;
                else if (call.owner.equals("net/minecraft/util/Mth") && named(call, "ceil", "m_14165_")
                        && call.desc.equals("(D)I") && tags == MAXIMUM_DOUBLE) tags = MAXIMUM_ROUNDED;
                else if (call.owner.equals("java/lang/Math") && call.name.equals("max") && call.desc.equals("(II)I")
                        && tags == (DISPLAY | HEALTH)) tags = HISTORY_MAX;
                else if (call.owner.equals("java/lang/Math") && call.name.equals("max") && call.desc.equals("(II)I")
                        && tags == (MAXIMUM_ROUNDED | HISTORY_MAX)) tags = RENDER_MAX;
                else if (ceil(call)) {
                    if (tags == HEALTH_FLOAT) tags = HEALTH;
                    else if (tags == ABS_FLOAT) tags = ABS;
                    else tags = changed(tags);
                } else tags = changed(tags);
            } else tags = changed(tags);
            return wrap(basic.naryOperation(insn, args.stream().map(Origin::basic).toList()), tags);
        }
        @Override public void returnOperation(AbstractInsnNode insn, Origin value, Origin expected) throws AnalyzerException { basic.returnOperation(insn, value.basic, expected.basic); }
        @Override public Origin merge(Origin a, Origin b) {
            int tags = a.tags == b.tags ? a.tags : CHANGED;
            return wrap(basic.merge(a.basic, b.basic), tags);
        }
    }
}
