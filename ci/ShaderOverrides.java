import com.winlator.deck.ShaderLibraries;

/** The app's own check and setting, for ci/shader-check.sh. */
public class ShaderOverrides {
    public static void main(String[] args) {
        System.out.println(args.length > 0 ? ShaderLibraries.damaged(new java.io.File(args[0])) : ShaderLibraries.overrides("mscoree,mshtml=d"));
    }
}
