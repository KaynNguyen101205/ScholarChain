import java.nio.file.*; import java.nio.file.attribute.*; import java.util.*;
public class Fifo {
  public static void main(String[] a) throws Exception {
    String mode = a[1];
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get(a[0]))) {
      SecureDirectoryStream<Path> sds = (SecureDirectoryStream<Path>) ds;
      if (mode.equals("segattr")) {
        BasicFileAttributes b = sds.getFileAttributeView(Paths.get("decisions"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes();
        System.out.println("segattr: dir=" + b.isDirectory() + " regular=" + b.isRegularFile() + " other=" + b.isOther());
      } else if (mode.equals("segopen")) {
        System.out.println("segopen: start"); System.out.flush();
        try { sds.newDirectoryStream(Paths.get("decisions"), LinkOption.NOFOLLOW_LINKS).close(); System.out.println("segopen: opened"); }
        catch (Exception e) { System.out.println("segopen: refused " + e.getClass().getSimpleName() + " " + e.getMessage()); }
      } else if (mode.equals("fileattr")) {
        try (SecureDirectoryStream<Path> d2 = sds.newDirectoryStream(Paths.get("d2"), LinkOption.NOFOLLOW_LINKS)) {
          BasicFileAttributes b = d2.getFileAttributeView(Paths.get("part-0"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes();
          System.out.println("fileattr: regular=" + b.isRegularFile() + " other=" + b.isOther() + " fileKey=" + b.fileKey());
        }
      } else if (mode.equals("fileopen")) {
        try (SecureDirectoryStream<Path> d2 = sds.newDirectoryStream(Paths.get("d2"), LinkOption.NOFOLLOW_LINKS)) {
          System.out.println("fileopen: start"); System.out.flush();
          d2.newByteChannel(Paths.get("part-0"), new HashSet<OpenOption>(List.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))).close();
          System.out.println("fileopen: opened");
        }
      } else if (mode.equals("missing")) {
        try { sds.getFileAttributeView(Paths.get("nope"), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes(); }
        catch (Exception e) { System.out.println("missing: " + e.getClass().getName()); }
      }
    }
  }
}
