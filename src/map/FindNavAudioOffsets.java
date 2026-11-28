import java.io.File;
import java.util.Map;
import org.jf.dexlib2.DexFileFactory;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.dexbacked.instruction.DexBackedInstruction;
import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction;
import org.jf.dexlib2.iface.instruction.OneRegisterInstruction;

public class FindNavAudioOffsets {
    public static void main(String[] args) throws Exception {
        int expectedUsage = Integer.parseInt(args[1]);
        var container = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(30));
        var dex = container.getEntry("classes21.dex").getDexFile();
        var methods = Map.of(
                "Lcom/autosdk/bussiness/common/AudioTrackFactory;", "makeNaviAudioAttributes",
                "Lk/e/d/o0/k;", "d");
        int found = 0;
        for (var type : dex.getClasses()) {
            String targetMethod = methods.get(type.getType());
            if (targetMethod == null) continue;
            for (var method : type.getMethods()) {
                if (!targetMethod.equals(method.getName()) || !method.getParameters().isEmpty()
                        || method.getImplementation() == null) continue;
                for (var instruction : method.getImplementation().getInstructions()) {
                    if (instruction.getOpcode() == Opcode.CONST_16
                            && ((NarrowLiteralInstruction)instruction).getNarrowLiteral() == expectedUsage) {
                        System.out.println(((DexBackedInstruction)instruction).instructionStart + " "
                                + ((OneRegisterInstruction)instruction).getRegisterA() + " " + method);
                        found++;
                    }
                }
            }
        }
        if (found != methods.size()) throw new IllegalStateException("Expected two matching audio constants, got " + found);
    }
}
