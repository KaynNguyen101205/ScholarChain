package scholarchain.spark.collab

import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{ResearcherId, StableIds, TimeWindow}
import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.KnownGraph.{letter, workName, ResearcherOf}
import scholarchain.spark.collab.KnownGraphExpected._

/** Every per-window value of record 02 (nodes, P, C, T, A, M with tied works, W, coreness, edges,
  * first/last years, supporting works, ce1 IDs, totals, components, largest fraction, singletons,
  * paths, supplied-partition bridges), registered as tests against `checked`. KnownGraphSpec runs
  * them on w1-w6; UncertaintySpec runs them on w1-w7, because record 08 states that adding w7
  * leaves all of them identical. Only the work counts differ, and they come from `workCounts`.
  */
trait Record02Checks { this: AnyFunSuite =>

  protected def checked: CollabResult

  /** (input, included, excluded) works per window. */
  protected def workCounts: Map[String, (Long, Long, Long)]

  private def result: CollabResult = checked

  private def frac(num: Long, den: Long, eNum: Long, eDen: Long): Boolean = num * eDen == eNum * den

  protected def record02Tests(label: String): Unit = {
    for (w <- All) {
      test(
        label + " " + w.id + ": node set (node inclusion rule) and P, C, T, A, M with every tied work, W"
      ) {
        val actual = rowsIn(result.table("researcher-metrics"), w.id)
          .map(r => letter(r.getAs[String]("researcherId")) -> r)
          .toMap
        assertResult(w.nodes.keySet)(actual.keySet)
        w.nodes.foreach { case (l, e) =>
          val r = actual(l)
          withClue(w.id + " " + l + ": ") {
            assertResult(e.p, "P")(long(r, "works"))
            assertResult(e.c, "C")(long(r, "distinctCoauthors"))
            assertResult(e.t, "T")(long(r, "coauthorSlots"))
            val (t, p) = (long(r, "coauthorSlots"), long(r, "works"))
            assert(
              frac(t, p, e.aNum, e.aDen),
              "A = " + t + "/" + p + ", expected " + e.aNum + "/" + e.aDen
            )
            assert(
              math.abs(r.getAs[Double]("avgCoauthorsPerWork") - e.aNum.toDouble / e.aDen) < 1e-12
            )
            assertResult(e.m, "M")(long(r, "maxCoauthors"))
            assertResult(e.m + 1, "max team size (authors) = M + 1")(long(r, "maxTeamSize"))
            assertResult(e.mWorks, "every work tied for M")(
              strings(r, "maxCoauthorWorkIds").map(workName)
            )
            assertResult(e.w, "W")(long(r, "weightedDegree"))
            assertResult(e.coreness, "coreness")(long(r, "coreness"))
          }
        }
      }

      test(
        label + " " + w.id + ": edges, weights, first/last years, supporting works and ce1 IDs"
      ) {
        val actual = rowsIn(result.table("coauthor-edges"), w.id).map { r =>
          Edge(
            letter(r.getAs[String]("researcherA")),
            letter(r.getAs[String]("researcherB")),
            long(r, "weight"),
            r.getAs[Int]("firstYear"),
            r.getAs[Int]("lastYear"),
            strings(r, "supportingWorkIds").map(workName)
          ) -> r.getAs[String]("edgeId")
        }
        assertResult(w.edges.toSet)(actual.map(_._1).toSet)
        assertResult(w.edgeCount)(actual.size.toLong)
        val Array(s, e) = w.id.split("-").map(_.toInt)
        actual.foreach { case (edge, id) =>
          val expectedId = ok(
            StableIds.coauthorEdgeId(
              ok(ResearcherId.parse(ResearcherOf(edge.a))),
              ok(ResearcherId.parse(ResearcherOf(edge.b))),
              ok(TimeWindow.create(s, e)),
              CollabModel.EdgePolicyVersion
            )
          ).value
          assertResult(expectedId)(id)
        }
      }

      test(
        label + " " + w.id + ": totals, components, largest fraction (tie-aware), singletons, work counts"
      ) {
        val Vector(s) = rowsIn(result.table("window-summary"), w.id)
        assertResult(w.nodes.size.toLong, "nodes")(long(s, "nodes"))
        assertResult(w.edgeCount, "edges")(long(s, "edges"))
        assertResult(w.totalWeight, "total weight")(long(s, "totalWeight"))
        assertResult(w.sumC, "sum C")(long(s, "sumDegree"))
        assertResult(w.sumW, "sum W")(long(s, "sumWeightedDegree"))
        assertResult(w.components.size.toLong, "components")(long(s, "components"))
        assert(
          frac(
            long(s, "largestComponentFractionNumerator"),
            long(s, "largestComponentFractionDenominator"),
            w.largestNum,
            w.largestDen
          ),
          "largest fraction"
        )
        assertResult(w.largestNum)(long(s, "largestComponentSize"))
        assertResult(w.largestDen)(long(s, "largestComponentFractionDenominator"))
        assertResult(w.largestTie, "components tied for largest")(
          long(s, "largestComponentTieCount")
        )
        assertResult(w.singletons, "singletons")(long(s, "singletons"))
        assertResult(workCounts(w.id)._1, "input works")(long(s, "inputWorks"))
        assertResult(workCounts(w.id)._2, "included works")(long(s, "includedWorks"))
        assertResult(workCounts(w.id)._3, "excluded works")(long(s, "excludedWorks"))
        assertResult(w.nodes.size.toLong)(result.count("window." + w.id + ".nodes"))
        assertResult(w.totalWeight)(result.count("window." + w.id + ".totalWeight"))

        val comps = rowsIn(result.table("components"), w.id)
          .groupBy(_.getAs[String]("componentId"))
          .values
          .map(_.map(r => letter(r.getAs[String]("researcherId"))).toSet)
          .toSet
        assertResult(w.components)(comps)
        val largest =
          rowsIn(result.table("component-summary"), w.id).filter(_.getAs[Boolean]("isLargest"))
        assertResult(w.largestTie)(largest.size.toLong)
      }

      test(
        label + " " + w.id + ": selected shortest paths keep reachable, unreachable and missing distinct"
      ) {
        val actual = rowsIn(result.table("paths"), w.id).map { r =>
          (letter(r.getAs[String]("sourceId")), letter(r.getAs[String]("targetId"))) -> r
        }.toMap
        val hops = rowsIn(result.table("path-hops"), w.id)
        w.paths.foreach { e =>
          val r = actual((e.source, e.target))
          withClue(w.id + " " + e.source + "->" + e.target + ": ") {
            assertResult(e.status)(r.getAs[String]("status"))
            assertResult(e.hops)(optLong(r, "hops"))
            assertResult(e.path)(strings(r, "path").map(letter))
            val missing = strings(r, "missingEndpoints").map(letter)
            if (e.status == "MISSING_RESEARCHER")
              assertResult(Vector(e.source, e.target).filterNot(w.nodes.contains))(missing)
            else assert(missing.isEmpty)
            val mine = hops
              .filter(h =>
                letter(h.getAs[String]("sourceId")) == e.source && letter(
                  h.getAs[String]("targetId")
                ) == e.target
              )
              .sortBy(_.getAs[Int]("hopIndex"))
            assertResult(e.hopWorks)(mine.map(h => strings(h, "supportingWorkIds").map(workName)))
            mine.foreach(h => assert(h.getAs[String]("edgeId") != null))
          }
        }
      }

      test(
        label + " " + w.id + ": SUPPLIED-partition bridge metrics {A,B,C},{D,E,F},{G} with the isolate convention"
      ) {
        val actual = rowsIn(
          result.table("bridge-metrics").filter(col("partitionKind") === "SUPPLIED"),
          w.id
        ).map(r => letter(r.getAs[String]("researcherId")) -> r).toMap
        assertResult(w.bridges.keySet)(actual.keySet)
        w.bridges.foreach { case (l, e) =>
          val r = actual(l)
          withClue(w.id + " " + l + ": ") {
            assertResult("reference-ABC-DEF-G")(r.getAs[String]("partitionLabel"))
            assertResult(Some(e.cross), "cross-community degree")(
              optLong(r, "crossCommunityDegree")
            )
            assertResult(Some(e.external), "external communities")(
              optLong(r, "externalCommunities")
            )
            e.participation match {
              case None =>
                assertResult("ISOLATE")(r.getAs[String]("status"))
                assert(r.isNullAt(r.fieldIndex("participation")))
                assertResult(0L)(long(r, "degree"))
              case Some((num, den)) =>
                assertResult("OK")(r.getAs[String]("status"))
                assert(
                  frac(
                    long(r, "participationNumerator"),
                    long(r, "participationDenominator"),
                    num,
                    den
                  ),
                  "participation " + long(r, "participationNumerator") + "/" +
                    long(r, "participationDenominator") + ", expected " + num + "/" + den
                )
            }
          }
        }
      }
    }
  }
}
