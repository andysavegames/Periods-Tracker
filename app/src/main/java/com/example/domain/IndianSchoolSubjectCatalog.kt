package com.example.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Curated Indian school subject catalog (Classes 1–12 across CBSE, KV, ICSE, and State Boards).
 *
 * Powers two flows:
 * 1. Offline OCR & AI Vision timetable cell normalization: keeps familiar timetable short codes
 *    (such as VE, CI, CLA, EVS, SST, CS, IP, PHE) while repairing common camera/OCR typos and
 *    Class 1–12 section confusions, with safe fallback to cleaned raw text for custom duties.
 * 2. Live quick-tap subject suggestion chips in manual period & scan-review editors.
 */
data class IndianSubjectEntry(
    val code: String,
    val fullName: String,
    val shortAliases: List<String> = emptyList(),
    val fullAliases: List<String> = emptyList(),
    val ocrVariants: List<String> = emptyList(),
    val gradeBand: String = "1–12",
    val popularRank: Int = 100
) {
    val chipLabel: String
        get() = if (code.equals(fullName, ignoreCase = true)) {
            code
        } else {
            "$code · $fullName"
        }
}

object IndianSchoolSubjectCatalog {

    val entries: List<IndianSubjectEntry> = listOf(
        // Core KV / CBSE Computer, Vocational & Activity subjects (high-frequency timetable codes)
        IndianSubjectEntry(
            code = "COMPUTER",
            fullName = "Computer",
            shortAliases = listOf("COMP", "CMP"),
            fullAliases = listOf("COMPUTER", "COMPUTERS"),
            ocrVariants = listOf("COMPUTFR", "COMPUTR", "COMPUIER", "COMPU1ER", "C0MPUTER", "CONPUTER", "COMPUTFR", "CCMPUTER", "OMPUTER"),
            gradeBand = "1–12",
            popularRank = 1
        ),
        IndianSubjectEntry(
            code = "CI",
            fullName = "Computer",
            shortAliases = listOf("CI", "C.I"),
            fullAliases = listOf("COMPUTER INSTRUCTOR"),
            ocrVariants = listOf("C1", "CL"),
            gradeBand = "1–12",
            popularRank = 2
        ),
        IndianSubjectEntry(
            code = "VE",
            fullName = "Vocational Education",
            shortAliases = listOf("VE", "V.E", "VOC", "VOC ED"),
            fullAliases = listOf("VOCATIONAL", "VOCATIONAL ED", "VOCATIONAL EDUCATION"),
            ocrVariants = listOf("V3", "VF"),
            gradeBand = "6–12",
            popularRank = 3
        ),
        IndianSubjectEntry(
            code = "ART",
            fullName = "Art Education",
            shortAliases = listOf("ART", "AE", "ART ED"),
            fullAliases = listOf("ART EDUCATION", "ARTS"),
            ocrVariants = listOf("JART", "LART", "RTA", "AR1", "AFT", "4RT"),
            gradeBand = "1–12",
            popularRank = 4
        ),
        IndianSubjectEntry(
            code = "LIBRARY",
            fullName = "Library",
            shortAliases = listOf("LIB", "LIB."),
            fullAliases = listOf("LIBRARY"),
            ocrVariants = listOf("BRARY", "LBRARY", "UBRARY", "LIBRAR", "LRI", "L1BRARY", "LIBR4RY", "IIBRARY", "LIBARY"),
            gradeBand = "1–12",
            popularRank = 5
        ),
        IndianSubjectEntry(
            code = "GAMES",
            fullName = "Games / Sports",
            shortAliases = listOf("GMS", "GAME"),
            fullAliases = listOf("GAMES", "SPORTS"),
            ocrVariants = listOf("GAMFS", "G4MES", "GAME5", "GANES", "CAMES"),
            gradeBand = "1–12",
            popularRank = 6
        ),
        IndianSubjectEntry(
            code = "CLA",
            fullName = "Computer Literacy Activity",
            shortAliases = listOf("CLA", "C.L.A"),
            fullAliases = listOf("COMPUTER LITERACY"),
            ocrVariants = listOf("C1A", "CL4", "CIA"),
            gradeBand = "1–8",
            popularRank = 7
        ),

        // Core Primary & Middle School (Classes 1–8) & Secondary (Classes 9–10)
        IndianSubjectEntry(
            code = "ENG",
            fullName = "English",
            shortAliases = listOf("ENG", "EN"),
            fullAliases = listOf("ENGLISH"),
            ocrVariants = listOf("ENGL1SH", "ENGIISH", "FNG", "FNGLISH", "ENGUSH", "ENGLSH"),
            gradeBand = "1–12",
            popularRank = 8
        ),
        IndianSubjectEntry(
            code = "HIN",
            fullName = "Hindi",
            shortAliases = listOf("HIN", "HND", "HI"),
            fullAliases = listOf("HINDI"),
            ocrVariants = listOf("H1NDI", "HIND1", "HINOI", "H1N", "H1ND1"),
            gradeBand = "1–12",
            popularRank = 9
        ),
        IndianSubjectEntry(
            code = "MATHS",
            fullName = "Mathematics",
            shortAliases = listOf("MATH", "MATHS", "MTH", "MAT"),
            fullAliases = listOf("MATHEMATICS", "APPLIED MATH", "APPLIED MATHS"),
            ocrVariants = listOf("MATH5", "MATHE", "M4TH", "M4THS", "MA1HS", "NATHS", "MATHSS"),
            gradeBand = "1–12",
            popularRank = 10
        ),
        IndianSubjectEntry(
            code = "EVS",
            fullName = "Environmental Studies",
            shortAliases = listOf("EVS", "E.V.S", "ENV"),
            fullAliases = listOf("ENVIRONMENTAL STUDIES", "ENVIRONMENTAL SCIENCE"),
            ocrVariants = listOf("EV5", "E\\/S", "FV5", "FVS", "EYS"),
            gradeBand = "1–5",
            popularRank = 11
        ),
        IndianSubjectEntry(
            code = "SCI",
            fullName = "Science",
            shortAliases = listOf("SCI", "SC"),
            fullAliases = listOf("SCIENCE", "GENERAL SCIENCE"),
            ocrVariants = listOf("SCIFNCE", "5CIENCE", "SC1ENCE", "SC1", "5CI", "SCIENCC", "SOIENCE"),
            gradeBand = "3–10",
            popularRank = 12
        ),
        IndianSubjectEntry(
            code = "SST",
            fullName = "Social Science",
            shortAliases = listOf("SST", "S.ST", "S.S.T", "SOC SCI", "SS"),
            fullAliases = listOf("SOCIAL SCIENCE", "SOCIAL STUDIES"),
            ocrVariants = listOf("5ST", "S5T", "55T", "S.5T", "SS1"),
            gradeBand = "3–10",
            popularRank = 13
        ),
        IndianSubjectEntry(
            code = "SANSKRIT",
            fullName = "Sanskrit",
            shortAliases = listOf("SKT", "SANS", "SAN", "SNS"),
            fullAliases = listOf("SANSKRIT"),
            ocrVariants = listOf("SANSKR1T", "5ANSKRIT", "SANSKRII", "SANSKRT", "SK1"),
            gradeBand = "6–12",
            popularRank = 14
        ),

        // Senior Secondary Science (Classes 11–12)
        IndianSubjectEntry(
            code = "PHY",
            fullName = "Physics",
            shortAliases = listOf("PHY", "PH"),
            fullAliases = listOf("PHYSICS"),
            ocrVariants = listOf("P4Y", "PHV", "PHYS1CS", "PHY5ICS", "PHVSICS"),
            gradeBand = "9–12",
            popularRank = 15
        ),
        IndianSubjectEntry(
            code = "CHEM",
            fullName = "Chemistry",
            shortAliases = listOf("CHEM", "CHM", "CH"),
            fullAliases = listOf("CHEMISTRY"),
            ocrVariants = listOf("CHFM", "CHEM1STRY", "CHFMISTRY", "CHEMIS1RY"),
            gradeBand = "9–12",
            popularRank = 16
        ),
        IndianSubjectEntry(
            code = "BIO",
            fullName = "Biology",
            shortAliases = listOf("BIO", "BI"),
            fullAliases = listOf("BIOLOGY", "BIOTECH", "BIOTECHNOLOGY"),
            ocrVariants = listOf("B1O", "B10", "B1OLOGY", "BI0LOGY", "8IO"),
            gradeBand = "9–12",
            popularRank = 17
        ),
        IndianSubjectEntry(
            code = "CS",
            fullName = "Computer Science",
            shortAliases = listOf("CS", "C.S", "CSC"),
            fullAliases = listOf("COMPUTER SCIENCE"),
            ocrVariants = listOf("C5", "C.5"),
            gradeBand = "11–12",
            popularRank = 18
        ),
        IndianSubjectEntry(
            code = "IP",
            fullName = "Informatics Practices",
            shortAliases = listOf("IP", "I.P"),
            fullAliases = listOf("INFORMATICS PRACTICES", "INFORMATICS"),
            ocrVariants = listOf("1P", "I.P."),
            gradeBand = "11–12",
            popularRank = 19
        ),
        IndianSubjectEntry(
            code = "IT",
            fullName = "Information Technology",
            shortAliases = listOf("IT", "I.T"),
            fullAliases = listOf("INFORMATION TECHNOLOGY"),
            ocrVariants = listOf("1T", "I.T."),
            gradeBand = "9–12",
            popularRank = 20
        ),
        IndianSubjectEntry(
            code = "AI",
            fullName = "Artificial Intelligence",
            shortAliases = listOf("AI", "A.I"),
            fullAliases = listOf("ARTIFICIAL INTELLIGENCE"),
            ocrVariants = listOf("A1", "4I"),
            gradeBand = "6–12",
            popularRank = 21
        ),

        // Senior Secondary Commerce (Classes 11–12)
        IndianSubjectEntry(
            code = "ACC",
            fullName = "Accountancy",
            shortAliases = listOf("ACC", "ACCT", "ACCTS", "AC"),
            fullAliases = listOf("ACCOUNTANCY", "ACCOUNTS"),
            ocrVariants = listOf("ACC0UNTS", "ACC0UNTANCY", "4CC"),
            gradeBand = "11–12",
            popularRank = 22
        ),
        IndianSubjectEntry(
            code = "BST",
            fullName = "Business Studies",
            shortAliases = listOf("BST", "B.ST", "B.S.T", "BS", "BUS ST"),
            fullAliases = listOf("BUSINESS STUDIES", "BUSINESS"),
            ocrVariants = listOf("B5T", "8ST", "B.5T"),
            gradeBand = "11–12",
            popularRank = 23
        ),
        IndianSubjectEntry(
            code = "ECO",
            fullName = "Economics",
            shortAliases = listOf("ECO", "ECON"),
            fullAliases = listOf("ECONOMICS"),
            ocrVariants = listOf("EC0", "EC0NOMICS", "FCO", "ECON0MICS"),
            gradeBand = "9–12",
            popularRank = 24
        ),
        IndianSubjectEntry(
            code = "ENT",
            fullName = "Entrepreneurship",
            shortAliases = listOf("ENT", "EP"),
            fullAliases = listOf("ENTREPRENEURSHIP"),
            ocrVariants = listOf("FN1"),
            gradeBand = "11–12",
            popularRank = 35
        ),

        // Senior Secondary Humanities / Arts (Classes 11–12)
        IndianSubjectEntry(
            code = "HIST",
            fullName = "History",
            shortAliases = listOf("HIST", "HIS"),
            fullAliases = listOf("HISTORY"),
            ocrVariants = listOf("H1ST", "H1STORY", "HIS1ORY"),
            gradeBand = "6–12",
            popularRank = 25
        ),
        IndianSubjectEntry(
            code = "GEO",
            fullName = "Geography",
            shortAliases = listOf("GEO", "GEOG"),
            fullAliases = listOf("GEOGRAPHY"),
            ocrVariants = listOf("GE0", "GE0GRAPHY", "CFO"),
            gradeBand = "6–12",
            popularRank = 26
        ),
        IndianSubjectEntry(
            code = "POL SCI",
            fullName = "Political Science",
            shortAliases = listOf("POL", "POL SCI", "POL. SCI", "PS", "CIVICS"),
            fullAliases = listOf("POLITICAL SCIENCE", "POLITY", "CIVICS"),
            ocrVariants = listOf("P0L", "P0L SCI", "CIV1CS"),
            gradeBand = "6–12",
            popularRank = 27
        ),
        IndianSubjectEntry(
            code = "SOC",
            fullName = "Sociology",
            shortAliases = listOf("SOC", "SOCIO"),
            fullAliases = listOf("SOCIOLOGY"),
            ocrVariants = listOf("5OC", "S0C", "S0CIOLOGY"),
            gradeBand = "11–12",
            popularRank = 36
        ),
        IndianSubjectEntry(
            code = "PSY",
            fullName = "Psychology",
            shortAliases = listOf("PSY", "PSYCH"),
            fullAliases = listOf("PSYCHOLOGY"),
            ocrVariants = listOf("P5Y", "PSYCH0LOGY"),
            gradeBand = "11–12",
            popularRank = 37
        ),
        IndianSubjectEntry(
            code = "HOME SCI",
            fullName = "Home Science",
            shortAliases = listOf("HS", "H.SC", "HOME SCI", "H.SCI"),
            fullAliases = listOf("HOME SCIENCE"),
            ocrVariants = listOf("H0ME SCI"),
            gradeBand = "9–12",
            popularRank = 38
        ),
        IndianSubjectEntry(
            code = "LEGAL",
            fullName = "Legal Studies",
            shortAliases = listOf("LEGAL", "LS"),
            fullAliases = listOf("LEGAL STUDIES"),
            ocrVariants = listOf("LFGAL"),
            gradeBand = "11–12",
            popularRank = 45
        ),

        // Co-Scholastic, Physical Education, Languages & Labs (Classes 1–12)
        IndianSubjectEntry(
            code = "PHE",
            fullName = "Physical Education",
            shortAliases = listOf("PHE", "P.H.E", "PE", "P.E", "PED", "P&HE"),
            fullAliases = listOf("PHYSICAL EDUCATION", "HEALTH & PE"),
            ocrVariants = listOf("PHF", "P4E"),
            gradeBand = "1–12",
            popularRank = 28
        ),
        IndianSubjectEntry(
            code = "WE",
            fullName = "Work Education",
            shortAliases = listOf("WE", "W.E", "W.EX", "SUPW"),
            fullAliases = listOf("WORK EDUCATION", "WORK EXPERIENCE", "SUPW"),
            ocrVariants = listOf("W3", "WF"),
            gradeBand = "1–12",
            popularRank = 29
        ),
        IndianSubjectEntry(
            code = "CCA",
            fullName = "Co-Curricular Activities",
            shortAliases = listOf("CCA", "C.C.A"),
            fullAliases = listOf("CO CURRICULAR", "ACTIVITIES", "ACTIVITY"),
            ocrVariants = listOf("CC4"),
            gradeBand = "1–12",
            popularRank = 30
        ),
        IndianSubjectEntry(
            code = "MUSIC",
            fullName = "Music",
            shortAliases = listOf("MUS"),
            fullAliases = listOf("MUSIC", "VOCAL MUSIC"),
            ocrVariants = listOf("MUS1C", "MU5IC", "MVSIC"),
            gradeBand = "1–12",
            popularRank = 31
        ),
        IndianSubjectEntry(
            code = "DANCE",
            fullName = "Dance",
            shortAliases = listOf("DNC"),
            fullAliases = listOf("DANCE"),
            ocrVariants = listOf("D4NCE", "DANCF"),
            gradeBand = "1–12",
            popularRank = 39
        ),
        IndianSubjectEntry(
            code = "YOGA",
            fullName = "Yoga",
            shortAliases = listOf("YG"),
            fullAliases = listOf("YOGA"),
            ocrVariants = listOf("Y0GA", "VOGA"),
            gradeBand = "1–12",
            popularRank = 32
        ),
        IndianSubjectEntry(
            code = "PT",
            fullName = "Physical Training",
            shortAliases = listOf("PT", "P.T", "PET"),
            fullAliases = listOf("PHYSICAL TRAINING"),
            ocrVariants = listOf("P1"),
            gradeBand = "1–10",
            popularRank = 33
        ),
        IndianSubjectEntry(
            code = "GK",
            fullName = "General Knowledge",
            shortAliases = listOf("GK", "G.K"),
            fullAliases = listOf("GENERAL KNOWLEDGE"),
            ocrVariants = listOf("6K", "CK"),
            gradeBand = "1–8",
            popularRank = 34
        ),
        IndianSubjectEntry(
            code = "MORAL",
            fullName = "Value / Moral Education",
            shortAliases = listOf("ME", "M.SC", "VAL ED", "VALUE ED", "MORAL"),
            fullAliases = listOf("MORAL SCIENCE", "VALUE EDUCATION", "LIFE SKILLS"),
            ocrVariants = listOf("M0RAL"),
            gradeBand = "1–8",
            popularRank = 40
        ),
        IndianSubjectEntry(
            code = "DRAWING",
            fullName = "Drawing / Craft",
            shortAliases = listOf("DRG", "DRW", "CRAFT"),
            fullAliases = listOf("DRAWING", "CRAFT", "FINE ARTS", "PAINTING"),
            ocrVariants = listOf("DRAW1NG", "ORAWING"),
            gradeBand = "1–12",
            popularRank = 41
        ),
        IndianSubjectEntry(
            code = "ATL",
            fullName = "Atal Tinkering Lab",
            shortAliases = listOf("ATL", "STEM", "ROBOTICS", "CODING"),
            fullAliases = listOf("ATAL TINKERING LAB", "ROBOTICS", "CODING"),
            ocrVariants = listOf("A1L", "4TL"),
            gradeBand = "6–12",
            popularRank = 42
        ),
        IndianSubjectEntry(
            code = "NCC",
            fullName = "NCC / Scouts & Guides",
            shortAliases = listOf("NCC", "SCOUT", "BSG", "GUIDE"),
            fullAliases = listOf("SCOUTS", "SCOUTS & GUIDES"),
            ocrVariants = listOf("N0C"),
            gradeBand = "6–12",
            popularRank = 43
        ),
        IndianSubjectEntry(
            code = "STAT",
            fullName = "Statistics",
            shortAliases = listOf("STAT", "STATS"),
            fullAliases = listOf("STATISTICS"),
            ocrVariants = listOf("5TAT", "STA1S"),
            gradeBand = "11–12",
            popularRank = 46
        ),
        IndianSubjectEntry(
            code = "EG",
            fullName = "Engineering Graphics",
            shortAliases = listOf("EG", "E.G"),
            fullAliases = listOf("ENGINEERING GRAPHICS"),
            ocrVariants = listOf("F.G"),
            gradeBand = "11–12",
            popularRank = 47
        ),
        IndianSubjectEntry(
            code = "URDU",
            fullName = "Urdu",
            shortAliases = listOf("URD"),
            fullAliases = listOf("URDU"),
            ocrVariants = listOf("URDV"),
            gradeBand = "1–12",
            popularRank = 48
        ),
        IndianSubjectEntry(
            code = "FRENCH",
            fullName = "French",
            shortAliases = listOf("FR", "FRE"),
            fullAliases = listOf("FRENCH"),
            ocrVariants = listOf("FRFNCH"),
            gradeBand = "6–12",
            popularRank = 49
        ),
        IndianSubjectEntry(
            code = "GERMAN",
            fullName = "German",
            shortAliases = listOf("GER", "GRM"),
            fullAliases = listOf("GERMAN"),
            ocrVariants = listOf("GFRMAN"),
            gradeBand = "6–12",
            popularRank = 50
        ),
        IndianSubjectEntry(
            code = "PUNJABI",
            fullName = "Punjabi",
            shortAliases = listOf("PBI", "PUN"),
            fullAliases = listOf("PUNJABI"),
            ocrVariants = listOf("PUNJ4BI"),
            gradeBand = "1–12",
            popularRank = 51
        ),
        IndianSubjectEntry(
            code = "BENGALI",
            fullName = "Bengali",
            shortAliases = listOf("BEN", "BNG"),
            fullAliases = listOf("BENGALI"),
            ocrVariants = listOf("BFNGALI"),
            gradeBand = "1–12",
            popularRank = 52
        ),
        IndianSubjectEntry(
            code = "TAMIL",
            fullName = "Tamil",
            shortAliases = listOf("TAM"),
            fullAliases = listOf("TAMIL"),
            ocrVariants = listOf("TAM1L"),
            gradeBand = "1–12",
            popularRank = 53
        ),
        IndianSubjectEntry(
            code = "TELUGU",
            fullName = "Telugu",
            shortAliases = listOf("TEL"),
            fullAliases = listOf("TELUGU"),
            ocrVariants = listOf("TFLUGU"),
            gradeBand = "1–12",
            popularRank = 54
        ),
        IndianSubjectEntry(
            code = "MARATHI",
            fullName = "Marathi",
            shortAliases = listOf("MAR"),
            fullAliases = listOf("MARATHI"),
            ocrVariants = listOf("MARA1HI"),
            gradeBand = "1–12",
            popularRank = 55
        ),
        IndianSubjectEntry(
            code = "GUJARATI",
            fullName = "Gujarati",
            shortAliases = listOf("GUJ"),
            fullAliases = listOf("GUJARATI"),
            ocrVariants = listOf("GUJAR4TI"),
            gradeBand = "1–12",
            popularRank = 56
        ),
        IndianSubjectEntry(
            code = "KANNADA",
            fullName = "Kannada",
            shortAliases = listOf("KAN"),
            fullAliases = listOf("KANNADA"),
            ocrVariants = listOf("K4NNADA"),
            gradeBand = "1–12",
            popularRank = 57
        ),
        IndianSubjectEntry(
            code = "MALAYALAM",
            fullName = "Malayalam",
            shortAliases = listOf("MAL"),
            fullAliases = listOf("MALAYALAM"),
            ocrVariants = listOf("MAL4YALAM"),
            gradeBand = "1–12",
            popularRank = 58
        ),
        IndianSubjectEntry(
            code = "ODIA",
            fullName = "Odia",
            shortAliases = listOf("ODI", "ORIYA"),
            fullAliases = listOf("ODIA", "ORIYA"),
            ocrVariants = listOf("0DIA"),
            gradeBand = "1–12",
            popularRank = 59
        )
    )

    // Direct uppercase token -> canonical display token (preserves short codes and full forms as printed)
    private val exactTokenMap: Map<String, String> by lazy {
        val map = linkedMapOf<String, String>()
        for (e in entries) {
            map[e.code] = e.code
            for (alias in e.shortAliases) {
                val norm = alias.uppercase(Locale.ROOT)
                val canonical = norm.replace(".", "")
                map.putIfAbsent(norm, canonical)
                map.putIfAbsent(canonical, canonical)
            }
            for (full in e.fullAliases) {
                val norm = full.uppercase(Locale.ROOT)
                map.putIfAbsent(norm, norm)
            }
        }
        map
    }

    // Explicit OCR clip/typo -> canonical output
    private val ocrVariantMap: Map<String, String> by lazy {
        val map = linkedMapOf<String, String>()
        for (e in entries) {
            for (variant in e.ocrVariants) {
                val v = variant.uppercase(Locale.ROOT)
                val target = when {
                    v.length <= 4 && e.code.length <= 4 -> e.code
                    v.length >= 5 && e.fullAliases.any { it.length >= 5 && !it.contains(" ") } ->
                        e.fullAliases.first { it.length >= 5 && !it.contains(" ") }
                    else -> e.code
                }
                map.putIfAbsent(v, target)
            }
        }
        map
    }

    // Single-word candidate vocabulary for OCR-aware weighted fuzzy matching (length >= 3)
    private val fuzzyCandidates: List<String> by lazy {
        val set = linkedSetOf<String>()
        for (e in entries) {
            if (!e.code.contains(" ") && e.code.length >= 3) set.add(e.code)
            for (alias in e.shortAliases) {
                val clean = alias.uppercase(Locale.ROOT).replace(".", "")
                if (!clean.contains(" ") && clean.length >= 3) set.add(clean)
            }
            for (full in e.fullAliases) {
                val clean = full.uppercase(Locale.ROOT)
                if (!clean.contains(" ") && clean.length >= 4) set.add(clean)
            }
        }
        set.toList()
    }

    private val VALID_CLASS_SECTION_REGEX = Regex("^(?:[1-9]|1[0-2])[A-Z]?$")
    private val HYPHEN_CLASS_REGEX = Regex("^(1[0-2]|[1-9])[-/ ]([A-Z])$")

    private val ROMAN_GRADE_WITH_SECTION = mapOf(
        "IA" to "1A", "IB" to "1B", "IC" to "1C", "ID" to "1D", "IE" to "1E",
        "IIA" to "2A", "IIB" to "2B", "IIC" to "2C", "IID" to "2D",
        "IIIA" to "3A", "IIIB" to "3B", "IIIC" to "3C", "IIID" to "3D",
        "IVA" to "4A", "IVB" to "4B", "IVC" to "4C", "IVD" to "4D",
        "VA" to "5A", "VB" to "5B", "VC" to "5C", "VD" to "5D",
        "VIA" to "6A", "VIB" to "6B", "VIC" to "6C", "VID" to "6D",
        "VIIA" to "7A", "VIIB" to "7B", "VIIC" to "7C",
        "VIIIA" to "8A", "VIIIB" to "8B", "VIIIC" to "8C",
        "IXA" to "9A", "IXB" to "9B", "IXC" to "9C",
        "XA" to "10A", "XB" to "10B", "XC" to "10C", "XD" to "10D",
        "XIA" to "11A", "XIB" to "11B", "XIC" to "11C", "XID" to "11D",
        "XIIA" to "12A", "XIIB" to "12B", "XIIC" to "12C", "XIID" to "12D"
    )

    // Common OCR letter-for-digit and digit-for-letter confusions on trailing Class 1–12 tokens
    private val TRAILING_CLASS_OCR_FIXES = mapOf(
        // Classes 1–9
        "IA" to "1A", "IB" to "1B", "IC" to "1C", "ID" to "1D",
        "LA" to "1A", "LB" to "1B", "LC" to "1C",
        "ZA" to "2A", "ZB" to "2B", "ZC" to "2C",
        "JA" to "3A", "JB" to "3B", "JC" to "3C",
        "SA" to "5A", "SB" to "5B", "SC" to "5C", "SD" to "5D",
        "GA" to "6A", "GB" to "6B", "GC" to "6C",
        "BA" to "8A", "BB" to "8B", "BC" to "8C",
        "14" to "1A", "24" to "2A", "34" to "3A", "44" to "4A", "54" to "5A", "64" to "6A",
        "74" to "7A", "84" to "8A", "94" to "9A",
        "18" to "1B", "28" to "2B", "38" to "3B", "48" to "4B", "58" to "5B", "68" to "6B",
        "78" to "7B", "88" to "8B", "98" to "9B",
        // Classes 10–12
        "1OA" to "10A", "1OB" to "10B", "1OC" to "10C", "1OD" to "10D",
        "I0A" to "10A", "I0B" to "10B", "I0C" to "10C", "I0D" to "10D",
        "IOA" to "10A", "IOB" to "10B", "IOC" to "10C",
        "L0A" to "10A", "L0B" to "10B", "L0C" to "10C",
        "104" to "10A", "108" to "10B",
        "I1A" to "11A", "I1B" to "11B", "I1C" to "11C", "I1D" to "11D",
        "1IA" to "11A", "1IB" to "11B", "1IC" to "11C",
        "L1A" to "11A", "L1B" to "11B", "L1C" to "11C",
        "114" to "11A", "118" to "11B",
        "I2A" to "12A", "I2B" to "12B", "I2C" to "12C", "I2D" to "12D",
        "IZA" to "12A", "IZB" to "12B", "IZC" to "12C",
        "1ZA" to "12A", "1ZB" to "12B", "1ZC" to "12C",
        "L2A" to "12A", "L2B" to "12B", "L2C" to "12C",
        "124" to "12A", "128" to "12B"
    )

    private val CONFUSABLE_CHAR_GROUPS = listOf(
        setOf('0', 'O', 'Q', 'D'),
        setOf('1', 'I', 'L'),
        setOf('5', 'S'),
        setOf('2', 'Z'),
        setOf('8', 'B'),
        setOf('6', 'G'),
        setOf('4', 'A'),
        setOf('3', 'E', 'F'),
        setOf('V', 'Y', 'U'),
        setOf('C', 'G'),
        setOf('M', 'N'),
        setOf('R', 'K')
    )

    /**
     * Repairs OCR typos on a timetable cell's subject and trailing Class 1–12 section while
     * preserving printed short codes (e.g. VE 6A, CI 5A, SST 8B, CS 11A) and falling back safely
     * to cleaned raw text if no Indian Class 1–12 subject matches closely.
     */
    fun normalizeTimetableCell(upperCleanedText: String): String {
        val rawTokens = upperCleanedText.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .toMutableList()
        if (rawTokens.isEmpty()) return ""

        // Step 1: Extract & repair optional trailing Class 1–12 section token
        var classToken: String? = null
        if (rawTokens.size >= 2) {
            val candidateLast = rawTokens.last().replace(" ", "")
            val repairedClass = repairTrailingClassToken(candidateLast)
            val prevAlphaLen = rawTokens[rawTokens.lastIndex - 1].count { it.isLetter() }
            if (repairedClass != null && prevAlphaLen >= 2) {
                classToken = repairedClass
                rawTokens.removeAt(rawTokens.lastIndex)
            }
        }

        // Step 2: Normalize subject portion (multi-word exact first, then per-token fuzzy match)
        val subjectRaw = rawTokens.joinToString(" ")
        val normalizedSubject = normalizeSubjectPhrase(subjectRaw)

        return if (classToken != null && normalizedSubject.isNotEmpty()) {
            "$normalizedSubject $classToken"
        } else if (classToken != null) {
            classToken
        } else {
            normalizedSubject
        }
    }

    internal fun repairTrailingClassToken(rawToken: String): String? {
        val t = rawToken.trim().uppercase(Locale.ROOT)
        if (t.isEmpty()) return null

        // Already valid Class 1–12 (e.g. 5A, 10B, 11C, 12A, 6)
        if (VALID_CLASS_SECTION_REGEX.matches(t)) return t

        // Hyphenated / slashed form (e.g. 10-A -> 10A, 11/B -> 11B)
        HYPHEN_CLASS_REGEX.matchEntire(t)?.let { m ->
            return "${m.groupValues[1]}${m.groupValues[2]}"
        }

        // Roman numeral grade with section (e.g. XIA -> 11A, XIIB -> 12B, XA -> 10A)
        ROMAN_GRADE_WITH_SECTION[t]?.let { return it }

        // Known OCR digit/letter confusion (e.g. SB -> 5B, IB -> 1B, I2A -> 12A, 34 -> 3A)
        TRAILING_CLASS_OCR_FIXES[t]?.let { return it }

        return null
    }

    internal fun normalizeSubjectPhrase(rawSubject: String): String {
        val cleaned = rawSubject.trim().uppercase(Locale.ROOT)
        if (cleaned.isEmpty()) return ""

        // 1. Exact phrase match (keeps short codes like VE, CI, SST, CS, POL SCI, HOME SCI intact)
        exactTokenMap[cleaned]?.let { return it }
        val dotless = cleaned.replace(".", "")
        exactTokenMap[dotless]?.let { return it }

        // 2. Explicit OCR clip/typo match on full phrase
        ocrVariantMap[cleaned]?.let { return it }
        ocrVariantMap[dotless]?.let { return it }

        val words = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size == 1) {
            return normalizeSingleSubjectToken(words[0])
        }

        // For 2-word phrases, only repair first word if it's a clear OCR variant and keep custom multi-word duties safe
        val firstWord = words[0]
        val repairedFirst = ocrVariantMap[firstWord] ?: exactTokenMap[firstWord]
        return if (repairedFirst != null) {
            (listOf(repairedFirst) + words.drop(1)).joinToString(" ")
        } else {
            cleaned
        }
    }

    private fun normalizeSingleSubjectToken(token: String): String {
        val clean = token.trim().uppercase(Locale.ROOT)
        if (clean.isEmpty()) return ""

        exactTokenMap[clean]?.let { return it }
        val dotless = clean.replace(".", "")
        exactTokenMap[dotless]?.let { return it }
        ocrVariantMap[clean]?.let { return it }
        ocrVariantMap[dotless]?.let { return it }

        // Handle glued OCR artifacts where an extra noise letter sits before/after a short subject or digit-substituted code
        val deDigitized = deDigitizeShortCode(dotless)
        if (deDigitized != dotless) {
            exactTokenMap[deDigitized]?.let { return it }
        }

        // Confidence-gated OCR-weighted fuzzy match (only for tokens length >= 3 so custom 2-letter tags aren't mangled)
        if (dotless.length < 3) return clean

        var bestCandidate: String? = null
        var bestDistance = Double.POSITIVE_INFINITY

        for (candidate in fuzzyCandidates) {
            if (abs(candidate.length - dotless.length) > 2) continue
            val dist = ocrWeightedEditDistance(dotless, candidate)
            if (dist < bestDistance) {
                bestDistance = dist
                bestCandidate = candidate
            }
        }

        val candidate = bestCandidate ?: return clean
        val maxLen = max(dotless.length, candidate.length)
        // Strict threshold: prevents turning custom duties like "DUTY", "HOUSE", "GATE", "PRG" into subjects
        val maxAllowedDistance = when {
            maxLen <= 3 -> 0.55 // only near-exact OCR character confusions (e.g. 5ST -> SST, EV5 -> EVS, P4Y -> PHY)
            maxLen == 4 -> 0.90 // e.g. MATH5/M4TH, H1ND, CHFM
            maxLen <= 6 -> 1.35 // e.g. GAMFS -> GAMES, MATHE -> MATHS, H1NDI -> HINDI
            else -> 1.95 // e.g. COMPUTFR -> COMPUTER, SCIFNCE -> SCIENCE, BRARY -> LIBRARY
        }

        return if (bestDistance <= maxAllowedDistance) candidate else clean
    }

    private fun deDigitizeShortCode(token: String): String {
        if (token.none { it.isDigit() }) return token
        val sb = StringBuilder(token.length)
        for (ch in token) {
            sb.append(
                when (ch) {
                    '0' -> 'O'
                    '1' -> 'I'
                    '3' -> 'E'
                    '4' -> 'A'
                    '5' -> 'S'
                    '6' -> 'G'
                    '8' -> 'B'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private fun isOcrConfusable(a: Char, b: Char): Boolean {
        if (a == b) return true
        return CONFUSABLE_CHAR_GROUPS.any { group -> a in group && b in group }
    }

    private fun ocrWeightedEditDistance(a: String, b: String): Double {
        val m = a.length
        val n = b.length
        val dp = Array(m + 1) { DoubleArray(n + 1) }
        for (i in 0..m) dp[i][0] = i.toDouble()
        for (j in 0..n) dp[0][j] = j.toDouble()

        for (i in 1..m) {
            for (j in 1..n) {
                val subCost = when {
                    a[i - 1] == b[j - 1] -> 0.0
                    isOcrConfusable(a[i - 1], b[j - 1]) -> 0.35
                    else -> 1.0
                }
                val del = dp[i - 1][j] + 1.0
                val ins = dp[i][j - 1] + 1.0
                val sub = dp[i - 1][j - 1] + subCost
                dp[i][j] = min(del, min(ins, sub))
            }
        }
        return dp[m][n]
    }

    /**
     * Ranks Indian Class 1–12 subject suggestions for quick-tap chips while editing a period cell.
     */
    fun suggestSubjects(query: String, limit: Int = 14): List<IndianSubjectEntry> {
        val q = query.trim().uppercase(Locale.ROOT)
        if (q.isEmpty()) {
            return entries.sortedBy { it.popularRank }.take(limit)
        }

        val scored = entries.mapNotNull { entry ->
            val codeUp = entry.code.uppercase(Locale.ROOT)
            val fullUp = entry.fullName.uppercase(Locale.ROOT)
            val allAliases = (entry.shortAliases + entry.fullAliases).map { it.uppercase(Locale.ROOT) }

            val score = when {
                codeUp == q -> 0
                allAliases.any { it == q } -> 1
                codeUp.startsWith(q) -> 2
                allAliases.any { it.startsWith(q) } -> 3
                fullUp.startsWith(q) -> 4
                fullUp.split(" ", "/", "&").any { it.startsWith(q) } -> 5
                fullUp.contains(q) || allAliases.any { it.contains(q) } -> 6
                q.length >= 2 && ocrWeightedEditDistance(q, codeUp) <= 1.1 -> 7
                else -> return@mapNotNull null
            }
            Triple(entry, score, entry.popularRank)
        }

        return scored
            .sortedWith(compareBy<Triple<IndianSubjectEntry, Int, Int>> { it.second }.thenBy { it.third })
            .map { it.first }
            .take(limit)
    }

    /**
     * Splits a stored period string (e.g., "COMPUTER 5A", "VE 6A", "LIBRARY", "") into
     * separate (subject, classSection) values for the two-field editor UI.
     */
    fun splitSubjectAndClass(raw: String): Pair<String, String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "" to ""
        val parsed = ScheduleEngine.parsePeriodText(trimmed)
        if (parsed.isFree) return "" to ""
        return parsed.subject.trim() to parsed.className.orEmpty().trim()
    }

    /**
     * Combines separate Subject and Class/Section inputs back into the canonical period string.
     * Blank subject + blank class returns "" (Free period).
     */
    fun combineSubjectAndClass(subject: String, classSection: String): String {
        val cleanSubject = subject.trim().replace(Regex("\\s+"), " ")
        val cleanClass = classSection.trim().replace(Regex("\\s+"), "").uppercase(Locale.ROOT)
        return when {
            cleanSubject.isEmpty() && cleanClass.isEmpty() -> ""
            cleanSubject.isEmpty() -> cleanClass
            cleanClass.isEmpty() -> cleanSubject
            else -> "$cleanSubject $cleanClass"
        }
    }
}
