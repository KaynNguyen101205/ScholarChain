import java.nio.file.*; import java.nio.file.attribute.*; import java.nio.channels.*; import java.util.*;
public class Check2 {
  static Set<OpenOption> RO = new HashSet<>(List.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
  public static void main(String[] a) throws Exception {
    Path runLink = Paths.get(a[0], "R");
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(runLink)) {
      System.out.println("1 run dir via symlink: opened, secure=" + (ds instanceof SecureDirectoryStream));
      SecureDirectoryStream<Path> sds = (SecureDirectoryStream<Path>) ds;
      try { sds.newDirectoryStream(Paths.get("seglink"), LinkOption.NOFOLLOW_LINKS).close(); System.out.println("2 symlink segment: opened (BAD)"); }
      catch (Exception e) { System.out.println("2 symlink segment no-follow refused: " + e.getClass().getSimpleName()); }
      try (SecureDirectoryStream<Path> dec = sds.newDirectoryStream(Paths.get("decisions"), LinkOption.NOFOLLOW_LINKS)) {
        Object k1 = dec.getFileAttributeView(Paths.get("part-0"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes().fileKey();
        Object k2 = dec.getFileAttributeView(Paths.get("hard"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes().fileKey();
        System.out.println("3 hard link fileKey equal=" + Objects.equals(k1, k2));
        BasicFileAttributes sa = dec.getFileAttributeView(Paths.get("sub"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes();
        System.out.println("4 directory attrs before open: regular=" + sa.isRegularFile() + " dir=" + sa.isDirectory());
        try { dec.newByteChannel(Paths.get("sub"), RO).close(); System.out.println("5 directory opened for READ: yes"); }
        catch (Exception e) { System.out.println("5 directory open for READ refused: " + e.getClass().getSimpleName()); }
      }
    }
  }
}
