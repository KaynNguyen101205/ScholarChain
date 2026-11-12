import java.nio.file.*; import java.nio.file.attribute.*; import java.nio.channels.*; import java.nio.ByteBuffer; import java.util.*;
public class CompletionCheck {
  static final String NAME = "decision-run-completion.json";
  public static void main(String[] a) throws Exception {
    Path run = Paths.get(a[0]); String mode = a[1];
    if (mode.equals("naive")) {   // unsupported implementation: plain read by path
      System.out.println("naive: start"); System.out.flush();
      byte[] b = Files.readAllBytes(run.resolve(NAME));
      System.out.println("naive: read " + b.length + " bytes"); return;
    }
    // policy rule: attributes relative to the run-directory handle, no-follow, BEFORE any open
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(run)) {
      if (!(ds instanceof SecureDirectoryStream)) { System.out.println("checked: REJECT no SecureDirectoryStream"); return; }
      SecureDirectoryStream<Path> sds = (SecureDirectoryStream<Path>) ds;
      BasicFileAttributeView v = sds.getFileAttributeView(Paths.get(NAME), BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
      BasicFileAttributes b1;
      try { b1 = v.readAttributes(); } catch (NoSuchFileException e) { System.out.println("checked: ABSENT"); return; }
      if (!b1.isRegularFile() || b1.fileKey() == null) { System.out.println("checked: REJECT before open (regular=" + b1.isRegularFile() + " other=" + b1.isOther() + ")"); return; }
      try (SeekableByteChannel ch = sds.newByteChannel(Paths.get(NAME), new HashSet<OpenOption>(List.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)))) {
        BasicFileAttributes b2 = v.readAttributes();
        if (!b2.isRegularFile() || !Objects.equals(b1.fileKey(), b2.fileKey())) { System.out.println("checked: REJECT after open"); return; }
        ByteBuffer buf = ByteBuffer.allocate(4096); int n = ch.read(buf);
        System.out.println("checked: ACCEPT read " + n + " bytes fileKey=" + b1.fileKey());
      }
    }
  }
}
