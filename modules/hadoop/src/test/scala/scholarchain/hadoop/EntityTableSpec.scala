package scholarchain.hadoop

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*

// The entity table, its refusals, and the rewrite pass that gets entities to a parser with no DTD.
class EntityTableSpec extends AnyFunSuite {

  private def subset(body: String): DeclarationInput =
    DeclarationInput(DeclarationSource.InternalSubset, 0L, body)

  private def build(
      body: String,
      entities: EntityLimits = entityLimits
  ): Either[EntityTableRefused, EntityTable] =
    EntityTable.build(Vector(subset(body)), StandardCharsets.UTF_8, entities)

  private def table(body: String): EntityTable =
    build(body).fold(r => fail(r.toString), identity)

  private def assertRefused(body: String, reason: EntityRefusal): Unit =
    build(body) match {
      case Left(EntityTableRefused(found, _, _, _)) => assertResult(reason, body)(found)
      case other                                    => fail(body + " gave " + other)
    }

  private def documentWith(declarations: String, body: String): Array[Byte] =
    utf8(s"<!DOCTYPE dblp [$declarations]>" + doc(body))

  test("a literal value and numeric references are accepted, in both quote forms") {
    val built = table("""<!ENTITY a "x&#233;&#xE9;"> <!ENTITY b 'y'>""")
    assertResult(Some(Vector('x'.toInt, 233, 233)))(built.lookup("a"))
    assertResult(Some(Vector('y'.toInt)))(built.lookup("b"))
    assertResult(2)(built.size)
  }

  test("a supplementary character counts as one code point") {
    val limited = entityLimits.copy(maxEntityValueCodePoints = 1)
    val built = build("<!ENTITY a \"😀\"><!ENTITY b \"&#x1F600;\">", limited)
    assertResult(Some(Vector(0x1f600)))(built.toOption.flatMap(_.lookup("a")))
    assertResult(Some(Vector(0x1f600)))(built.toOption.flatMap(_.lookup("b")))
  }

  test("an empty value, comments, PIs and other declarations are accepted") {
    val built = table(
      """<!-- <!ENTITY hidden SYSTEM "x"> -->
        |<?note <!ENTITY hidden "x"> ?>
        |<!ELEMENT e (#PCDATA)>
        |<!ATTLIST e a CDATA "<>">
        |<!NOTATION n SYSTEM "n">
        |<!ENTITY empty "">""".stripMargin
    )
    assertResult(Some(Vector.empty))(built.lookup("empty"))
    assertResult(None)(built.lookup("hidden"))
    assertResult(3)(built.ignoredDeclarations)
  }

  test("an equal redeclaration is accepted once") {
    assertResult(1)(table("""<!ENTITY a "x"><!ENTITY a "&#120;">""").size)
  }

  test("refused: SYSTEM, PUBLIC and NDATA") {
    assertRefused("""<!ENTITY a SYSTEM "x">""", EntityRefusal.ExternalEntity)
    assertRefused("""<!ENTITY a PUBLIC "p" "x">""", EntityRefusal.ExternalEntity)
    assertRefused("""<!ENTITY a SYSTEM "x" NDATA n>""", EntityRefusal.ExternalEntity)
    assertRefused("""<!ENTITY a "x" NDATA n>""", EntityRefusal.ExternalEntity)
  }

  test("refused: parameter entities, as a declaration, a reference, or in a value") {
    assertRefused("""<!ENTITY % a "x">""", EntityRefusal.ParameterEntity)
    assertRefused("""<!ENTITY % a SYSTEM "x">""", EntityRefusal.ParameterEntity)
    assertRefused("%a;", EntityRefusal.ParameterEntity)
    assertRefused("""<!ENTITY a "%b;">""", EntityRefusal.ParameterEntity)
    assertRefused("""<!ENTITY a "100%">""", EntityRefusal.ParameterEntity)
  }

  test("refused: a value holding a reference, so nesting depth is exactly 0") {
    assertRefused("""<!ENTITY a "x"><!ENTITY b "&a;">""", EntityRefusal.NestedReference)
    assertRefused("""<!ENTITY b "&amp;">""", EntityRefusal.NestedReference)
    assertRefused("""<!ENTITY b "a & b">""", EntityRefusal.NestedReference)
    assertRefused("""<!ENTITY b "&#38;">""", EntityRefusal.NestedReference)
    assertRefused("""<!ENTITY b "&#38;a;">""", EntityRefusal.NestedReference)
  }

  test("refused: a value holding markup, literally or through a reference") {
    assertRefused("""<!ENTITY a "<b>">""", EntityRefusal.MarkupInValue)
    assertRefused("""<!ENTITY a "&#60;">""", EntityRefusal.MarkupInValue)
    assertRefused("""<!ENTITY a "&#x3C;">""", EntityRefusal.MarkupInValue)
  }

  test("refused: a redefinition with a different value, in one source or across two") {
    assertRefused("""<!ENTITY a "x"><!ENTITY a "y">""", EntityRefusal.Redefinition)
    val file = DeclarationInput(DeclarationSource.DeclarationsFile, 0L, """<!ENTITY a "y">""")
    val across = EntityTable.build(
      Vector(subset("""<!ENTITY a "x">"""), file),
      StandardCharsets.UTF_8,
      entityLimits
    )
    assertResult(Some(EntityRefusal.Redefinition))(across.left.toOption.map(_.reason))
    assertResult(Some(DeclarationSource.DeclarationsFile))(across.left.toOption.map(_.source))
  }

  test("refused: any declaration of a predefined name") {
    EntityTable.Predefined.foreach { name =>
      assertRefused(s"""<!ENTITY $name "x">""", EntityRefusal.Redefinition)
    }
  }

  test("refused: more entities than maxEntityCount, and the bound itself passes") {
    val limited = entityLimits.copy(maxEntityCount = 2)
    assert(build("""<!ENTITY a "x"><!ENTITY b "x">""", limited).isRight)
    build("""<!ENTITY a "x"><!ENTITY b "x"><!ENTITY c "x">""", limited) match {
      case Left(EntityTableRefused(EntityRefusal.TooManyEntities, _, _, _)) => ()
      case other                                                            => fail(other.toString)
    }
  }

  test("refused: a value above maxEntityValueCodePoints, counted after resolving references") {
    val limited = entityLimits.copy(maxEntityValueCodePoints = 2)
    assert(build("""<!ENTITY a "&#120;&#121;">""", limited).isRight)
    build("""<!ENTITY a "&#120;&#121;&#122;">""", limited) match {
      case Left(EntityTableRefused(EntityRefusal.ValueTooLong, _, _, _)) => ()
      case other                                                         => fail(other.toString)
    }
  }

  test("refused: a canonical table above maxEntityTableBytes") {
    val limited = entityLimits.copy(maxEntityTableBytes = 16)
    build("""<!ENTITY aaaaaaaaaa "xxxxxxxxxxxxxxxx">""", limited) match {
      case Left(EntityTableRefused(EntityRefusal.TableTooLarge, source, _, _)) =>
        assertResult(DeclarationSource.CanonicalTable)(source)
      case other => fail(other.toString)
    }
  }

  test("refused: whatever cannot be classified, rather than skipped") {
    Vector(
      "garbage",
      "<![INCLUDE[ x ]]>",
      "<!ENTITY>",
      "<!ENTITY a>",
      "<!ENTITY a x>",
      """<!ENTITY 1a "x">""",
      """<!ENTITY a "x""",
      """<!ENTITY a "x" junk>""",
      """<!ENTITY a "&#xD800;">""",
      """<!ENTITY a "&#1;">""",
      """<!ENTITY a "&#x110000;">""",
      """<!ENTITY a "&#xZZ;">""",
      """<!ENTITY a "&#;">""",
      "<!-- open",
      "<?note open",
      "<!ELEMENT e"
    ).foreach(assertRefused(_, EntityRefusal.MalformedDeclaration))
  }

  test("a refusal carries the byte offset of its declaration") {
    val prefix = "<!-- éé -->"
    val input = DeclarationInput(DeclarationSource.InternalSubset, 100L, prefix + "%a;")
    val refusal =
      EntityTable.build(Vector(input), StandardCharsets.UTF_8, entityLimits).left.toOption.get
    assertResult(100L + utf8(prefix).length)(refusal.offset)
  }

  test("a bad internal subset refuses the run before any record is read") {
    val bytes = documentWith("""<!ENTITY a SYSTEM "x">""", inproceedings("a/1"))
    planOf(bytes) match {
      case Left(EntityTableRefused(EntityRefusal.ExternalEntity, source, offset, _)) =>
        assertResult(DeclarationSource.InternalSubset)(source)
        assertResult("<!DOCTYPE dblp [".length.toLong)(offset)
      case other => fail(other.toString)
    }
  }

  test("two DOCTYPEs refuse the run") {
    planOf(utf8("<!DOCTYPE a><!DOCTYPE b><dblp/>")) match {
      case Left(EntityTableRefused(EntityRefusal.MalformedDeclaration, _, 12L, _)) => ()
      case other => fail(other.toString)
    }
  }

  test("a DOCTYPE this reader cannot read refuses the run") {
    planOf(utf8("""<!DOCTYPE d SYSTEM><dblp/>""")) match {
      case Left(EntityTableRefused(EntityRefusal.MalformedDeclaration, _, 0L, _)) => ()
      case other => fail(other.toString)
    }
  }

  test("bytes the document's encoding cannot decode refuse the run") {
    val bytes = utf8("<!DOCTYPE d [<!ENTITY a \"") ++ Array(0xff.toByte) ++ utf8("\">]><dblp/>")
    planOf(bytes) match {
      case Left(EntityTableRefused(EntityRefusal.MalformedDeclaration, _, _, _)) => ()
      case other => fail(other.toString)
    }
  }

  test("the canonical form is sorted by unsigned UTF-8, whatever the declaration order") {
    val one = table("""<!ENTITY b "y"><!ENTITY a "x"><!ENTITY Z "z">""")
    val two = table("""<!ENTITY Z "z"><!ENTITY a "x"><!ENTITY b "y">""")
    assertResult(one.canonical)(two.canonical)
    assertResult(one.digest)(two.digest)
    assertResult("entity-table-v1\nZ\t7a\na\t78\nb\t79\n")(one.canonical)
    assert(one.digest.startsWith("sha256:"))
    assert(table("""<!ENTITY a "x">""").digest != table("""<!ENTITY a "y">""").digest)
  }

  test("the canonical form reads back to the same table") {
    val built = table("<!ENTITY a \"x&#233;&#x1F600;\"><!ENTITY e \"\"><!ENTITY b \"y\">")
    val back = EntityTable.parseCanonical(built.canonical, entityLimits)
    assertResult(Some(built.canonical))(back.toOption.map(_.canonical))
    assertResult(built.lookup("a"))(back.toOption.flatMap(_.lookup("a")))
    assertResult(Some(Vector.empty))(back.toOption.flatMap(_.lookup("e")))
    assertResult(EntityTable.empty.canonical)(
      EntityTable.parseCanonical(EntityTable.empty.canonical, entityLimits).toOption.get.canonical
    )
  }

  test("a canonical table is checked as strictly as a document") {
    val v = "entity-table-v1\n"
    Vector(
      "" -> EntityRefusal.MalformedDeclaration,
      "wrong\n" -> EntityRefusal.MalformedDeclaration,
      v + "a\t78" -> EntityRefusal.MalformedDeclaration,
      v + "a\n" -> EntityRefusal.MalformedDeclaration,
      v + "a\tzz\n" -> EntityRefusal.MalformedDeclaration,
      v + "a\td800\n" -> EntityRefusal.MalformedDeclaration,
      v + "b\t78\na\t79\n" -> EntityRefusal.MalformedDeclaration,
      v + "a\t78\na\t79\n" -> EntityRefusal.MalformedDeclaration,
      v + "a\t3c\n" -> EntityRefusal.MarkupInValue,
      v + "a\t26\n" -> EntityRefusal.NestedReference,
      v + "lt\t78\n" -> EntityRefusal.Redefinition,
      v + "a\t78 78\n" -> EntityRefusal.ValueTooLong,
      v + "a\t78\nb\t78\nc\t78\n" -> EntityRefusal.TooManyEntities
    ).foreach { case (text, reason) =>
      val limited = entityLimits.copy(maxEntityCount = 2, maxEntityValueCodePoints = 1)
      EntityTable.parseCanonical(text, limited) match {
        case Left(EntityTableRefused(found, DeclarationSource.CanonicalTable, _, _)) =>
          assertResult(reason, text)(found)
        case other => fail(text + " gave " + other)
      }
    }
    assertResult(Some(EntityRefusal.TableTooLarge))(
      EntityTable
        .parseCanonical(v + "a\t78\n", entityLimits.copy(maxEntityTableBytes = 4))
        .left
        .toOption
        .map(_.reason)
    )
  }

  test("the planner carries the table, and the synthetic declarations file joins it") {
    val file = EntityTable
      .readDeclarations(resourceStream("entities.SYNTHETIC_TEST_ONLY.dtd"), entityLimits)
      .fold(r => fail(r.toString), identity)
    val bytes = documentWith("""<!ENTITY local "L">""", inproceedings("a/1"))
    val plan = planned(bytes, declarations = Some(file))
    assertResult(Some(Vector('L'.toInt)))(plan.entityTable.lookup("local"))
    assertResult(Some(Vector(233)))(plan.entityTable.lookup("synthEacute"))
    assertResult(Some(Vector(0x1f600)))(plan.entityTable.lookup("synthEmoji"))
    assertResult(Some(Vector.empty))(plan.entityTable.lookup("synthEmpty"))
    assertResult(5)(plan.entityTable.size)
    assertResult(1)(plan.entityTable.ignoredDeclarations)
  }

  test("the declarations resource is labelled test-only") {
    val text = new String(
      resourceStream("entities.SYNTHETIC_TEST_ONLY.dtd").readAllBytes(),
      StandardCharsets.UTF_8
    )
    assert(text.startsWith("<!-- SYNTHETIC_TEST_ONLY."), text)
  }

  test("a declarations file above the bound is refused without reading all of it") {
    val stream = new GeneratedStream(utf8(""), ' '.toByte, 1L << 24, utf8(""))
    val limited = entityLimits.copy(maxEntityTableBytes = 1024)
    EntityTable.readDeclarations(stream, limited) match {
      case Left(EntityTableRefused(EntityRefusal.TableTooLarge, _, 1024L, _)) => ()
      case other => fail(other.toString)
    }
    assertResult(1025L)(stream.bytesRead)
  }

  test("a declarations file that is not UTF-8 is refused") {
    val stream = new ByteArrayInputStream(Array(0xff.toByte))
    assert(EntityTable.readDeclarations(stream, entityLimits).isLeft)
  }

  // ---- the rewrite pass --------------------------------------------------------------------------

  private val rewriter =
    new EntityRewriter(
      table("""<!ENTITY e "&#233;"><!ENTITY two "ab"><!ENTITY empty "">"""),
      DocumentEncoding.Utf8,
      4
    )

  private def rewritten(text: String): String =
    rewriter.rewrite(utf8(text)).fold(r => fail(r.toString), new String(_, StandardCharsets.UTF_8))

  test("each allowlisted reference becomes numeric references, one per code point") {
    assertResult("<a>x&#233;y</a>")(rewritten("<a>x&e;y</a>"))
    assertResult("<a>&#97;&#98;</a>")(rewritten("<a>&two;</a>"))
    assertResult("<a></a>")(rewritten("<a>&empty;</a>"))
  }

  test("a reference in an attribute value is replaced too") {
    assertResult("""<a k="&#233;"/>""")(rewritten("""<a k="&e;"/>"""))
  }

  test("predefined and numeric references pass through") {
    val text = "<a>&lt;&gt;&amp;&apos;&quot;&#233;&#xE9;</a>"
    assertResult(text)(rewritten(text))
  }

  test("comments, CDATA and PIs are not rewritten, and an unknown name there is no problem") {
    val text = "<a><!-- &unknown; --><![CDATA[&unknown;]]><?p &unknown;?></a>"
    assertResult(text)(rewritten(text))
    assertResult("<a><!-- &e; -->&#233;</a>")(rewritten("<a><!-- &e; -->&e;</a>"))
    assertResult("<a><![CDATA[&e;]]>&#233;</a>")(rewritten("<a><![CDATA[&e;]]>&e;</a>"))
  }

  test("an unterminated comment does not read past the record") {
    assertResult("<a><!-- &unknown;")(rewritten("<a><!-- &unknown;"))
  }

  test("a & that forms no reference passes through for the parser to reject") {
    Vector("<a>x & y</a>", "<a>&;</a>", "<a>&e</a>", "<a>&").foreach { text =>
      assertResult(text)(rewritten(text))
    }
  }

  test("an unknown name is refused") {
    assertResult(Left(RewriteRefusal.UnresolvedEntity))(rewriter.rewrite(utf8("<a>&nope;</a>")))
  }

  test("the reference count stops at the bound, and the bound itself passes") {
    assert(rewriter.rewrite(utf8("<a>&e;&e;&e;&e;</a>")).isRight)
    assertResult(Left(RewriteRefusal.TooManyEntityRefs))(
      rewriter.rewrite(utf8("<a>&e;&e;&e;&e;&e;</a>"))
    )
  }

  test("predefined and numeric references do not count against the bound") {
    assert(rewriter.rewrite(utf8("<a>&amp;&amp;&amp;&amp;&amp;&#65;&#65;&#65;</a>")).isRight)
  }

  test("a record with nothing to replace is returned as it came") {
    val bytes = utf8("<a>plain</a>")
    assert(rewriter.rewrite(bytes).exists(_ eq bytes))
  }

  test("an ISO-8859-1 entity name is decoded in the document's encoding") {
    val built = table("<!ENTITY café \"x\">")
    val latin = new EntityRewriter(built, DocumentEncoding.Iso88591, 4)
    val bytes = "<a>&café;</a>".getBytes(StandardCharsets.ISO_8859_1)
    assertResult(Right("<a>&#120;</a>"))(
      latin.rewrite(bytes).map(new String(_, StandardCharsets.ISO_8859_1))
    )
  }

  test("through the pipeline, an allowlisted entity reaches the title as its character") {
    val body = "<title>Caf&e; &amp; &#233;</title>"
    val bytes = documentWith("""<!ENTITY e "&#233;">""", inproceedings("a/1", body))
    val Vector(AcceptedRecord(work, _, _)) = outcomes(bytes): @unchecked
    assertResult("Café & é")(work.title)
  }

  test("through the pipeline, the synthetic declarations file supplies an entity") {
    val file = EntityTable
      .readDeclarations(resourceStream("entities.SYNTHETIC_TEST_ONLY.dtd"), entityLimits)
      .toOption
    val body = "<title>Caf&synthEacute; &synthEmoji;</title>"
    val Vector(AcceptedRecord(work, _, _)) =
      outcomes(utf8(doc(inproceedings("a/1", body))), declarations = file): @unchecked
    assertResult("Café 😀")(work.title)
  }

  test("through the pipeline, an unknown name and too many references are counted rejects") {
    val unresolved = rejected(inproceedings("a/1", "<title>&nope;</title>"))
    assertResult(RejectReason.UnresolvedEntity)(unresolved.reason)
    assertResult(Some("a/1"))(unresolved.key)

    val many = documentWith(
      """<!ENTITY e "x">""",
      inproceedings("a/2", "<title>" + ("&e;" * 3) + "</title>") + inproceedings("a/3")
    )
    val all = outcomes(many, records = recordLimits.copy(maxEntityRefsPerRecord = 2))
    all(0) match {
      case RejectedRecord(reject, tally) =>
        assertResult(RejectReason.TooManyEntityRefs)(reject.reason)
        assertResult(Some("a/2"))(reject.key)
        assertResult(1L)(tally(DblpCounters.reject(RejectReason.TooManyEntityRefs)))
      case other => fail(other.toString)
    }
    assert(all(1).isInstanceOf[AcceptedRecord])
  }
}
