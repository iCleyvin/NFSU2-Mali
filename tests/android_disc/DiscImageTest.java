import com.nfsu2.androidevolved.DiscImageCheck;

/** Runs DiscImageCheck (it lives in the app's package to reach its package-private classes). */
public final class DiscImageTest {
    public static void main(String[] args) throws Exception { System.exit(DiscImageCheck.run(args[0])); }
}
