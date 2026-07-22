package testkit

/**
 * Shared CARF XML samples for tests. Keeping them as constants avoids
 * having to synchronise files under src/test/resources with the tests
 * that use them.
 */
object CarfFixtures {

  /** Fully schema-valid CARF: Entity RCASP + Individual crypto user with 2 RelevantTransactions (5 + 3 = 8 tx). */
  val ValidEntityRcasp: String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<CARF_OECD xmlns="urn:oecd:ties:carf:v1"
      |           xmlns:stf="urn:oecd:ties:carfstf:v5"
      |           version="1.5">
      |  <MessageSpec>
      |    <SendingEntityIN>SENDER-001</SendingEntityIN>
      |    <TransmittingCountry>GB</TransmittingCountry>
      |    <ReceivingCountry>US</ReceivingCountry>
      |    <MessageType>CARF</MessageType>
      |    <MessageRefId>MSG-1</MessageRefId>
      |    <MessageTypeIndic>CARF701</MessageTypeIndic>
      |    <ReportingPeriod>2024-12-31</ReportingPeriod>
      |    <Timestamp>2024-12-31T23:59:59</Timestamp>
      |  </MessageSpec>
      |  <CARFBody>
      |    <RCASP>
      |      <RCASP_ID>
      |        <Entity>
      |          <ResCountryCode>GB</ResCountryCode>
      |          <TIN issuedBy="GB">RCASP-TIN</TIN>
      |          <Name>Acme Crypto Ltd</Name>
      |          <Address>
      |            <CountryCode>GB</CountryCode>
      |            <AddressFix><City>London</City></AddressFix>
      |          </Address>
      |        </Entity>
      |      </RCASP_ID>
      |      <DocSpec>
      |        <stf:DocTypeIndic>OECD1</stf:DocTypeIndic>
      |        <stf:DocRefId>DOC-RCASP-1</stf:DocRefId>
      |      </DocSpec>
      |    </RCASP>
      |    <CryptoUsers>
      |      <UserID>
      |        <Individual>
      |          <ResCountryCode>GB</ResCountryCode>
      |          <TIN issuedBy="GB">USER-TIN</TIN>
      |          <Name><FirstName>Alice</FirstName><LastName>Smith</LastName></Name>
      |          <Address>
      |            <CountryCode>GB</CountryCode>
      |            <AddressFix><City>London</City></AddressFix>
      |          </Address>
      |          <BirthInfo><BirthDate>1990-01-01</BirthDate></BirthInfo>
      |        </Individual>
      |      </UserID>
      |      <RelevantTransactions>
      |        <CryptoAsset>BTC</CryptoAsset>
      |        <CryptoToCryptoIn>
      |          <NumberofTransactions>5</NumberofTransactions>
      |          <Amount currCode="USD">1.00</Amount>
      |          <NumberofUnits>0.5</NumberofUnits>
      |        </CryptoToCryptoIn>
      |      </RelevantTransactions>
      |      <RelevantTransactions>
      |        <CryptoAsset>ETH</CryptoAsset>
      |        <CryptoFiatOut>
      |          <NumberofTransactions>3</NumberofTransactions>
      |          <Amount currCode="USD">1.00</Amount>
      |          <NumberofUnits>0.5</NumberofUnits>
      |        </CryptoFiatOut>
      |      </RelevantTransactions>
      |      <DocSpec>
      |        <stf:DocTypeIndic>OECD1</stf:DocTypeIndic>
      |        <stf:DocRefId>DOC-USER-1</stf:DocRefId>
      |      </DocSpec>
      |    </CryptoUsers>
      |  </CARFBody>
      |</CARF_OECD>
      |""".stripMargin

  /** Same as above but RCASP is an Individual (tests the FirstName+LastName branch of the handler). */
  val ValidIndividualRcasp: String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<CARF_OECD xmlns="urn:oecd:ties:carf:v1"
      |           xmlns:stf="urn:oecd:ties:carfstf:v5"
      |           version="1.5">
      |  <MessageSpec>
      |    <TransmittingCountry>GB</TransmittingCountry>
      |    <ReceivingCountry>US</ReceivingCountry>
      |    <MessageType>CARF</MessageType>
      |    <MessageRefId>MSG-2</MessageRefId>
      |    <MessageTypeIndic>CARF701</MessageTypeIndic>
      |    <ReportingPeriod>2024-12-31</ReportingPeriod>
      |    <Timestamp>2024-12-31T23:59:59Z</Timestamp>
      |  </MessageSpec>
      |  <CARFBody>
      |    <RCASP>
      |      <RCASP_ID>
      |        <Individual>
      |          <ResCountryCode>GB</ResCountryCode>
      |          <TIN issuedBy="GB">P-TIN</TIN>
      |          <Name><FirstName>Bob</FirstName><LastName>Jones</LastName></Name>
      |          <Address>
      |            <CountryCode>GB</CountryCode>
      |            <AddressFix><City>Bristol</City></AddressFix>
      |          </Address>
      |          <BirthInfo><BirthDate>1985-05-05</BirthDate></BirthInfo>
      |        </Individual>
      |      </RCASP_ID>
      |      <DocSpec>
      |        <stf:DocTypeIndic>OECD1</stf:DocTypeIndic>
      |        <stf:DocRefId>DOC-RCASP-IND</stf:DocRefId>
      |      </DocSpec>
      |    </RCASP>
      |  </CARFBody>
      |</CARF_OECD>
      |""".stripMargin

  /** Two CARFBody entries in one message. Second body has no CryptoUsers (count = 0). */
  val ValidMultiBody: String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<CARF_OECD xmlns="urn:oecd:ties:carf:v1"
      |           xmlns:stf="urn:oecd:ties:carfstf:v5"
      |           version="1.5">
      |  <MessageSpec>
      |    <TransmittingCountry>GB</TransmittingCountry>
      |    <ReceivingCountry>US</ReceivingCountry>
      |    <MessageType>CARF</MessageType>
      |    <MessageRefId>MSG-3</MessageRefId>
      |    <MessageTypeIndic>CARF701</MessageTypeIndic>
      |    <ReportingPeriod>2024-12-31</ReportingPeriod>
      |    <Timestamp>2024-12-31T23:59:59</Timestamp>
      |  </MessageSpec>
      |  <CARFBody>
      |    <RCASP>
      |      <RCASP_ID>
      |        <Entity>
      |          <ResCountryCode>GB</ResCountryCode>
      |          <TIN issuedBy="GB">R-1</TIN>
      |          <Name>Body One RCASP</Name>
      |          <Address>
      |            <CountryCode>GB</CountryCode>
      |            <AddressFix><City>London</City></AddressFix>
      |          </Address>
      |        </Entity>
      |      </RCASP_ID>
      |      <DocSpec>
      |        <stf:DocTypeIndic>OECD1</stf:DocTypeIndic>
      |        <stf:DocRefId>DOC-B1</stf:DocRefId>
      |      </DocSpec>
      |    </RCASP>
      |  </CARFBody>
      |  <CARFBody>
      |    <RCASP>
      |      <RCASP_ID>
      |        <Entity>
      |          <ResCountryCode>GB</ResCountryCode>
      |          <TIN issuedBy="GB">R-2</TIN>
      |          <Name>Body Two RCASP</Name>
      |          <Address>
      |            <CountryCode>GB</CountryCode>
      |            <AddressFix><City>London</City></AddressFix>
      |          </Address>
      |        </Entity>
      |      </RCASP_ID>
      |      <DocSpec>
      |        <stf:DocTypeIndic>OECD1</stf:DocTypeIndic>
      |        <stf:DocRefId>DOC-B2</stf:DocRefId>
      |      </DocSpec>
      |    </RCASP>
      |  </CARFBody>
      |</CARF_OECD>
      |""".stripMargin

  /** Well-formed XML, missing MessageRefId + bad enum + bad date + bad timestamp. */
  val InvalidCarf: String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<CARF_OECD xmlns="urn:oecd:ties:carf:v1"
      |           xmlns:stf="urn:oecd:ties:carfstf:v5"
      |           version="1.5">
      |  <MessageSpec>
      |    <TransmittingCountry>GB</TransmittingCountry>
      |    <ReceivingCountry>US</ReceivingCountry>
      |    <MessageType>CARF</MessageType>
      |    <MessageTypeIndic>CARF999</MessageTypeIndic>
      |    <ReportingPeriod>not-a-date</ReportingPeriod>
      |    <Timestamp>not-a-timestamp</Timestamp>
      |  </MessageSpec>
      |</CARF_OECD>
      |""".stripMargin

  /** Not well-formed XML — SAX fatal error. */
  val Malformed: String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<CARF_OECD xmlns="urn:oecd:ties:carf:v1">
      |  <MessageSpec><TransmittingCountry>GB
      |""".stripMargin

  /** Empty document — SAX fatal error (no root element). */
  val Empty: String = ""

  // -- Classification helpers --------------------------------------------
  //
  // Small builders for the classification tests so we don't have to keep
  // pasting large XML strings.

  private def bodyRcaspEntity(
    docTypeIndic: String,
    docRefId: String,
    withOtherNexus: Boolean = false,
    cryptoUsers: Seq[String] = Nil, // each entry is a CryptoUsers DocTypeIndic
  ): String = {
    val otherNexusXml =
      if (withOtherNexus) """      <OtherNexus Nexus="CARF901" ResCountryCode="GB"/>""" + "\n"
      else ""

    val cryptoUsersXml = cryptoUsers.zipWithIndex.map { case (dti, i) =>
      s"""    <CryptoUsers>
         |      <UserID>
         |        <Individual>
         |          <ResCountryCode>GB</ResCountryCode>
         |          <TIN issuedBy="GB">USER-TIN-$i</TIN>
         |          <Name><FirstName>User$i</FirstName><LastName>Test</LastName></Name>
         |          <Address>
         |            <CountryCode>GB</CountryCode>
         |            <AddressFix><City>London</City></AddressFix>
         |          </Address>
         |          <BirthInfo><BirthDate>1990-01-01</BirthDate></BirthInfo>
         |        </Individual>
         |      </UserID>
         |      <RelevantTransactions>
         |        <CryptoAsset>BTC</CryptoAsset>
         |        <CryptoToCryptoIn>
         |          <NumberofTransactions>1</NumberofTransactions>
         |          <Amount currCode="USD">1.00</Amount>
         |          <NumberofUnits>0.1</NumberofUnits>
         |        </CryptoToCryptoIn>
         |      </RelevantTransactions>
         |      <DocSpec>
         |        <stf:DocTypeIndic>$dti</stf:DocTypeIndic>
         |        <stf:DocRefId>DOC-USER-$i</stf:DocRefId>
         |      </DocSpec>
         |    </CryptoUsers>""".stripMargin
    }.mkString("\n")

    s"""  <CARFBody>
       |    <RCASP>
       |      <RCASP_ID>
       |        <Entity>
       |          <ResCountryCode>GB</ResCountryCode>
       |          <TIN issuedBy="GB">RCASP-TIN</TIN>
       |          <Name>Some RCASP</Name>
       |          <Address>
       |            <CountryCode>GB</CountryCode>
       |            <AddressFix><City>London</City></AddressFix>
       |          </Address>
       |        </Entity>
       |      </RCASP_ID>
       |$otherNexusXml      <DocSpec>
       |        <stf:DocTypeIndic>$docTypeIndic</stf:DocTypeIndic>
       |        <stf:DocRefId>$docRefId</stf:DocRefId>
       |      </DocSpec>
       |    </RCASP>
       |$cryptoUsersXml
       |  </CARFBody>""".stripMargin
  }

  private def envelope(bodies: String): String =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<CARF_OECD xmlns="urn:oecd:ties:carf:v1"
       |           xmlns:stf="urn:oecd:ties:carfstf:v5"
       |           version="1.5">
       |  <MessageSpec>
       |    <TransmittingCountry>GB</TransmittingCountry>
       |    <ReceivingCountry>US</ReceivingCountry>
       |    <MessageType>CARF</MessageType>
       |    <MessageRefId>MSG-CLS</MessageRefId>
       |    <MessageTypeIndic>CARF701</MessageTypeIndic>
       |    <ReportingPeriod>2024-12-31</ReportingPeriod>
       |    <Timestamp>2024-12-31T23:59:59</Timestamp>
       |  </MessageSpec>
       |$bodies
       |</CARF_OECD>
       |""".stripMargin

  /** Test data (OECD10) — the whole file should be classified as test. */
  val ClassifyTestData: String =
    envelope(bodyRcaspEntity(docTypeIndic = "OECD10", docRefId = "DOC-TEST"))

  /** RCASP has an OtherNexus — hasOtherNexus should be true. */
  val ClassifyWithOtherNexus: String =
    envelope(bodyRcaspEntity(docTypeIndic = "OECD1", docRefId = "DOC-ONX", withOtherNexus = true))

  /** Two bodies whose RCASPs use different DocTypeIndics. */
  val ClassifyMultiBodyDocTypes: String =
    envelope(
      bodyRcaspEntity(docTypeIndic = "OECD1", docRefId = "DOC-B1") + "\n" +
      bodyRcaspEntity(docTypeIndic = "OECD2", docRefId = "DOC-B2")
    )

  /** Every CryptoUsers DocSpec is OECD2 → all-corrections. */
  val ClassifyAllCorrections: String =
    envelope(bodyRcaspEntity(
      docTypeIndic = "OECD2", docRefId = "DOC-CORR",
      cryptoUsers = Seq("OECD2", "OECD2"),
    ))

  /** Every CryptoUsers DocSpec is OECD3 → all-deletions. */
  val ClassifyAllDeletions: String =
    envelope(bodyRcaspEntity(
      docTypeIndic = "OECD3", docRefId = "DOC-DEL",
      cryptoUsers = Seq("OECD3"),
    ))

  /** Mixed CryptoUsers DocTypeIndics → neither all-corrections nor all-deletions. */
  val ClassifyMixedUserDocTypes: String =
    envelope(bodyRcaspEntity(
      docTypeIndic = "OECD1", docRefId = "DOC-MIX",
      cryptoUsers = Seq("OECD1", "OECD2"),
    ))

  // -- Named single-error fixtures ---------------------------------------
  //
  // Each entry below is a minimal CARF document that fails schema
  // validation for one specific reason. The filenames used by the tests
  // are chosen so that the PerformanceTest error report reads as
  // "missing-message-ref-id.xml: ..." rather than "bad-1.xml: ..." —
  // easier to eyeball when a run surfaces failures.

  /** Base helper — produces a minimal MessageSpec-only CARF file with
   *  each field overridable and required-field omissions expressible
   *  as `None`. */
  private def messageSpecOnly(
    transmittingCountry: Option[String] = Some("GB"),
    receivingCountry: String            = "US",
    messageType: Option[String]         = Some("CARF"),
    messageRefId: Option[String]        = Some("MSG-1"),
    messageTypeIndic: String            = "CARF701",
    reportingPeriod: String             = "2024-12-31",
    timestamp: String                   = "2024-12-31T23:59:59",
  ): String = {
    val lines = List(
      transmittingCountry.map(v => s"    <TransmittingCountry>$v</TransmittingCountry>"),
      Some(s"    <ReceivingCountry>$receivingCountry</ReceivingCountry>"),
      messageType.map(v => s"    <MessageType>$v</MessageType>"),
      messageRefId.map(v => s"    <MessageRefId>$v</MessageRefId>"),
      Some(s"    <MessageTypeIndic>$messageTypeIndic</MessageTypeIndic>"),
      Some(s"    <ReportingPeriod>$reportingPeriod</ReportingPeriod>"),
      Some(s"    <Timestamp>$timestamp</Timestamp>"),
    ).flatten.mkString("\n")

    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<CARF_OECD xmlns="urn:oecd:ties:carf:v1" version="1.5">
       |  <MessageSpec>
       |$lines
       |  </MessageSpec>
       |</CARF_OECD>
       |""".stripMargin
  }

  val MissingMessageRefId: String        = messageSpecOnly(messageRefId = None)
  val MissingMessageType: String         = messageSpecOnly(messageType = None)
  val MissingTransmittingCountry: String = messageSpecOnly(transmittingCountry = None)
  val BadMessageType: String             = messageSpecOnly(messageType = Some("NOT-CARF"))
  val BadMessageTypeIndic: String        = messageSpecOnly(messageTypeIndic = "CARF999")
  val BadReportingPeriod: String         = messageSpecOnly(reportingPeriod = "not-a-date")
  val BadTimestamp: String               = messageSpecOnly(timestamp = "not-a-time")
  val BadTransmittingCountry: String     = messageSpecOnly(transmittingCountry = Some("ZZ"))
  val BadReceivingCountry: String        = messageSpecOnly(receivingCountry = "XX")

  /**
   * Ordered list of (descriptive filename, malformed XML). Consumers
   * that need a large batch of distinct invalid files (e.g. the perf
   * test's ">10 invalid files" report branch) can iterate this
   * directly.
   *
   * The `multiple-errors.xml` entry re-uses [[InvalidCarf]] so we also
   * exercise the "errs.length > 3" branch of the report.
   */
  val MalformedSamplesByExpectedError: Seq[(String, String)] = Seq(
    "missing-message-ref-id.xml"       -> MissingMessageRefId,
    "missing-message-type.xml"         -> MissingMessageType,
    "missing-transmitting-country.xml" -> MissingTransmittingCountry,
    "bad-message-type.xml"             -> BadMessageType,
    "bad-message-type-indic.xml"       -> BadMessageTypeIndic,
    "bad-reporting-period.xml"         -> BadReportingPeriod,
    "bad-timestamp.xml"                -> BadTimestamp,
    "bad-transmitting-country.xml"     -> BadTransmittingCountry,
    "bad-receiving-country.xml"        -> BadReceivingCountry,
    "malformed-xml.xml"                -> Malformed,
    "empty.xml"                        -> Empty,
    "multiple-errors.xml"              -> InvalidCarf,
  )

  /**
   * Valid CARF containing every optional MessageSpec child (Warning,
   * Contact) so the handler's `case _ =>` fallthrough for unrecognised
   * MessageSpec children gets exercised. Timestamp uses a "-" offset
   * to exercise the offset-detection branch in the handler.
   */
  val ValidWithOptionalHeader: String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<CARF_OECD xmlns="urn:oecd:ties:carf:v1"
      |           xmlns:stf="urn:oecd:ties:carfstf:v5"
      |           version="1.5">
      |  <MessageSpec>
      |    <TransmittingCountry>GB</TransmittingCountry>
      |    <ReceivingCountry>US</ReceivingCountry>
      |    <MessageType>CARF</MessageType>
      |    <Warning>caution</Warning>
      |    <Contact>ops@example.com</Contact>
      |    <MessageRefId>MSG-OPT</MessageRefId>
      |    <MessageTypeIndic>CARF701</MessageTypeIndic>
      |    <ReportingPeriod>2024-12-31</ReportingPeriod>
      |    <Timestamp>2024-12-31T23:59:59-05:00</Timestamp>
      |  </MessageSpec>
      |</CARF_OECD>
      |""".stripMargin
}
