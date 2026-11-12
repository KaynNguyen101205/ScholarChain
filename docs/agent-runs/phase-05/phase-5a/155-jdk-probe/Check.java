import java.nio.file.*; import java.nio.file.attribute.*; import java.nio.channels.*; import java.util.*;
public class Check {
  public static void main(String[] a) throws Exception {
    Path run = Paths.get(a[0]);
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(run)) {
      System.out.println("SecureDirectoryStream: " + (ds instanceof SecureDirectoryStream));
      SecureDirectoryStream<Path> sds = (SecureDirectoryStream<Path>) ds;
      try (SecureDirectoryStream<Path> dec = sds.newDirectoryStream(Paths.get("decisions"), LinkOption.NOFOLLOW_LINKS)) {
        BasicFileAttributeView v = dec.getFileAttributeView(Paths.get("part-0"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        BasicFileAttributes b1 = v.readAttributes();
        try (SeekableByteChannel ch = dec.newByteChannel(Paths.get("part-0"), new HashSet<OpenOption>(List.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)))) {
          BasicFileAttributes b2 = v.readAttributes();
          System.out.println("regular=" + b1.isRegularFile() + "/" + b2.isRegularFile() + " fileKey=" + b1.fileKey() + " equal=" + Objects.equals(b1.fileKey(), b2.fileKey()) + " size=" + ch.size());
        }
        try { dec.newByteChannel(Paths.get("alias"), new HashSet<OpenOption>(List.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))); System.out.println("alias opened (BAD)"); }
        catch (Exception e) { System.out.println("alias no-follow open refused: " + e.getClass().getSimpleName()); }
        BasicFileAttributes al = dec.getFileAttributeView(Paths.get("alias"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes();
        System.out.println("alias isSymbolicLink=" + al.isSymbolicLink());
      }
    }
  }
}
