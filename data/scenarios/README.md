# Scenario fixtures

Small, named CARF XML files used by `ScenariosSpec`
(`src/test/scala/scenarios/ScenariosSpec.scala`). Each file is a
minimal instance document that exercises one specific behaviour of
the parser or of the `FileClassification` output. The filename is the
scenario; a comment at the top of each file spells out the expected
result.

## What's here

| File                                      | What it tests                                                                 |
| ----------------------------------------- | ----------------------------------------------------------------------------- |
| `production-typical.xml`                  | Baseline — Entity RCASP + Individual user, everything OECD1                   |
| `test-data-oecd10-rcasp.xml`              | `isTestData = true` via **RCASP** DocSpec = `OECD10`                          |
| `test-data-oecd11-user.xml`               | `isTestData = true` via **CryptoUsers** DocSpec = `OECD11`                    |
| `has-other-nexus.xml`                     | `hasOtherNexus = true` — RCASP carries an `<OtherNexus>` element              |
| `no-crypto-users.xml`                     | `hasCryptoUsers = false`; guards the "no vacuous-true" rule on `allUsers*`    |
| `all-users-corrections.xml`               | Every CryptoUsers DocSpec = `OECD2` → `allCryptoUsersAreCorrections = true`   |
| `all-users-deletions.xml`                 | Every CryptoUsers DocSpec = `OECD3` → `allCryptoUsersAreDeletions = true`     |
| `users-mixed-doctypes.xml`                | CryptoUsers DocSpecs are mixed → neither "all users" flag is true             |
| `multi-body-different-doctypes.xml`       | Two CARFBody entries, different RCASP DocSpecs → `rcaspDocTypeIndics` list    |
| `too-many-schema-errors.xml` *(generated)*| 150 invalid `<ResCountryCode>ZZ</ResCountryCode>` — 300+ errors → truncation at `maxErrors = 200` |

## Regenerating the generated fixture

Only `too-many-schema-errors.xml` is generated (checking in 150
identical lines by hand isn't useful). Recreate it with:

```shell
sbt "runMain apps.ScenarioGenerator"
```

Pass an explicit count as the first arg if you need a different total,
e.g. `sbt "runMain apps.ScenarioGenerator 500"`.

## Performance smoke

The scenarios spec includes one test that generates a large valid
CARF file on the fly (`apps.XmlGenerator`), parses it, verifies the
classification flags come out correctly, and asserts a lower bound on
throughput. It defaults to **10 MB** so a `sbt test` run stays under
about a second; scale it up to prove the 250 MB target locally:

```shell
sbt -Dscenario.large.mb=250 "testOnly scenarios.ScenariosSpec"
```

### Why classification is not a performance hit

The extra work the handler does for `FileClassification` is:

1. One `String` equality check (`localName == "DocTypeIndic"`) per
   `endElement`. Fails immediately for 99% of the file. Effectively
   free — JVM branch predictors love it.
2. When `localName` **is** `DocTypeIndic` (dozens of times in a large
   file, not millions), a `Set.contains` lookup and a couple of
   path-stack head comparisons. All O(1).
3. `startElement` records `hasOtherNexus` / `hasCryptoUsers` similarly
   — a couple of string compares.

XSD validation itself does far more work per element (namespace lookup,
type coercion, enum matching against ISO 3166 / 4217 tables). The
classification layer is orders of magnitude cheaper than the XSD work
already happening. The `sbt -Dscenario.large.mb=250` run is what
you'd point at anyone who wants to verify empirically.
