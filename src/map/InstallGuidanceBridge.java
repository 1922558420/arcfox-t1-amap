import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jf.dexlib2.DexFileFactory;
import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.builder.MutableMethodImplementation;
import org.jf.dexlib2.builder.instruction.BuilderInstruction35c;
import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.DexFile;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.FiveRegisterInstruction;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.immutable.ImmutableMethod;
import org.jf.dexlib2.immutable.reference.ImmutableMethodReference;
import org.jf.dexlib2.rewriter.DexRewriter;
import org.jf.dexlib2.rewriter.MethodRewriter;
import org.jf.dexlib2.rewriter.Rewriter;
import org.jf.dexlib2.rewriter.RewriterModule;
import org.jf.dexlib2.rewriter.Rewriters;

public final class InstallGuidanceBridge {
    private static final String OWNER = "Lcom/autosdk/drive/navi/NaviService;";
    private static final String BRIDGE = "Llocal/arcfoxt1/navigation/ArcfoxGuidanceBridge;";
    private static final String INTENT = "Landroid/content/Intent;";
    private static final Opcodes OPCODES = Opcodes.forApi(30);
    private static final Map<String, String> TARGETS = Map.of(
            "sendNaviInfoBroadcast", "sendGuide", "sendNaviStopBroadcast", "sendStop");

    public static void main(String[] args) throws Exception {
        var apk = DexFileFactory.loadDexContainer(new File(args[0]), OPCODES);
        var original = apk.getEntry("classes22.dex").getDexFile();
        var bridge = DexFileFactory.loadDexFile(new File(args[1]), OPCODES);
        Map<String, Integer> patched = new HashMap<>();
        var rewriter = new DexRewriter(new RewriterModule() {
            @Override public Rewriter<Method> getMethodRewriter(Rewriters rewriters) {
                return new MethodRewriter(rewriters) {
                    @Override public Method rewrite(Method method) {
                        String target = TARGETS.get(method.getName());
                        if (target == null || !OWNER.equals(method.getDefiningClass())
                                || method.getImplementation() == null) return super.rewrite(method);
                        var code = new MutableMethodImplementation(method.getImplementation());
                        var instructions = code.getInstructions();
                        for (int i = 0; i < instructions.size(); i++) {
                            var instruction = instructions.get(i);
                            if (!(instruction instanceof ReferenceInstruction ref)
                                    || !(ref.getReference() instanceof MethodReference called)
                                    || !"Landroid/app/Service;".equals(called.getDefiningClass())
                                    || !"sendBroadcast".equals(called.getName())
                                    || !called.getParameterTypes().equals(List.of(INTENT))) continue;
                            if (instruction.getOpcode() != Opcode.INVOKE_VIRTUAL
                                    || !(instruction instanceof FiveRegisterInstruction registers)
                                    || registers.getRegisterCount() != 2) throw new IllegalStateException("Unexpected broadcast call shape");
                            var methodReference = new ImmutableMethodReference(BRIDGE, target,
                                    List.of("Landroid/content/Context;", INTENT), "V");
                            code.replaceInstruction(i, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2,
                                    registers.getRegisterC(), registers.getRegisterD(), 0, 0, 0, methodReference));
                            patched.merge(method.getName(), 1, Integer::sum);
                            return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(),
                                    method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                                    method.getHiddenApiRestrictions(), code);
                        }
                        return super.rewrite(method);
                    }
                };
            }
        });
        Set<ClassDef> classes = new LinkedHashSet<>(rewriter.getDexFileRewriter().rewrite(original).getClasses());
        if (bridge.getClasses().size() != 1 || !BRIDGE.equals(bridge.getClasses().iterator().next().getType())) {
            throw new IllegalStateException("Unexpected bridge classes");
        }
        classes.addAll(bridge.getClasses());
        DexFileFactory.writeDexFile(args[2], new DexFile() {
            @Override public Set<? extends ClassDef> getClasses() { return classes; }
            @Override public Opcodes getOpcodes() { return original.getOpcodes(); }
        });
        if (!patched.equals(Map.of("sendNaviInfoBroadcast", 1, "sendNaviStopBroadcast", 1))) {
            throw new IllegalStateException("Unexpected replacement count: " + patched);
        }
        var result = DexFileFactory.loadDexFile(new File(args[2]), OPCODES);
        if (result.getClasses().size() != original.getClasses().size() + 1) throw new IllegalStateException("Unexpected class count");
        var navigation = result.getClasses().stream().filter(type -> OWNER.equals(type.getType())).findFirst().orElseThrow();
        Set<String> calls = new LinkedHashSet<>();
        for (var method : navigation.getMethods()) {
            if (!TARGETS.containsKey(method.getName()) || method.getImplementation() == null) continue;
            for (var insn : method.getImplementation().getInstructions()) {
                if (insn instanceof ReferenceInstruction ref && ref.getReference() instanceof MethodReference called
                        && BRIDGE.equals(called.getDefiningClass()) && TARGETS.get(method.getName()).equals(called.getName())) calls.add(method.getName());
            }
        }
        if (!calls.equals(TARGETS.keySet())) throw new IllegalStateException("Navigation winding verification failed");
        System.out.println("Verified both native guidance callbacks and original classes");
    }
}
