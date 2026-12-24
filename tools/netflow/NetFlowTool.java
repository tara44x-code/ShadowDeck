import com.winlator.deck.NetFlow;
import java.nio.file.*;

/** Command line front of the app's NetFlow, for tests. */
public class NetFlowTool {
    public static void main(String[] args) throws Exception {
        byte[] out = NetFlow.straighten(Files.readAllBytes(Paths.get(args[0])));
        if (out == null) { System.out.println("nothing to do"); System.exit(3); }
        Files.write(Paths.get(args[1]), out);
        System.out.println("written " + out.length);
    }
}
