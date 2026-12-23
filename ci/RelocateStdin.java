import com.winlator.core.PathRelocator;

/** Applies the app's own relocation to a tar stream (names, links and contents keep their length). */
public class RelocateStdin {
    public static void main(String[] args) throws Exception {
        PathRelocator out = new PathRelocator(new java.io.BufferedOutputStream(System.out, 1 << 16));
        System.in.transferTo(out);
        out.close();
    }
}
