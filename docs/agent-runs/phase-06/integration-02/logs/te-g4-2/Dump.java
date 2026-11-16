import org.apache.spark.sql.*;
import java.nio.file.*;
import java.util.*;
// Read-only dump of parquet tables to JSON lines, using plain Spark only (no ScholarChain classes).
public class Dump {
  public static void main(String[] a) throws Exception {
    String out = a[0];
    SparkSession s = SparkSession.builder().master("local[1]").appName("te-g4-2-dump")
      .config("spark.ui.enabled","false").config("spark.local.dir", out + "/spark-tmp")
      .config("spark.sql.warehouse.dir", out + "/spark-tmp/wh").getOrCreate();
    s.sparkContext().setLogLevel("ERROR");
    for (int i = 1; i + 1 < a.length; i += 2) {
      String name = a[i], path = a[i+1];
      Dataset<Row> d = s.read().parquet(path);
      List<String> rows = new ArrayList<>(d.toJSON().collectAsList());
      Collections.sort(rows);
      Path p = Paths.get(out, name + ".jsonl");
      Files.createDirectories(p.getParent());
      Files.write(p, rows);
      Files.write(Paths.get(out, name + ".schema.txt"), d.schema().treeString().getBytes());
      System.out.println("DUMP " + name + " rows=" + rows.size());
    }
    s.stop();
  }
}
