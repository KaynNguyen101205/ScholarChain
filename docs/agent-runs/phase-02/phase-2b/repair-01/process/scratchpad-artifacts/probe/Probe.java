import org.apache.hadoop.conf.Configuration;
public class Probe {
  public static void main(String[] a) {
    switch (a[0]) {
      case "ctor-defaults-only": new Configuration(); System.out.println("OK constructed, no get"); break;
      case "false-setget": { Configuration c = new Configuration(false); c.set("t.k","v"); System.out.println("OK get=" + c.get("t.k") + " int=" + c.getInt("t.u", 7) + " fs=" + c.get("fs.defaultFS")); break; }
      case "defaults-get": { Configuration c = new Configuration(); System.out.println("OK fs.defaultFS=" + c.get("fs.defaultFS")); break; }
      case "defaults-setget": { Configuration c = new Configuration(); c.set("t.k","v"); System.out.println("OK get=" + c.get("t.k")); break; }
    }
  }
}
