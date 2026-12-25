package app.meinplayer.core

/**
 * Bringt Sendernamen verschiedener Quellen auf einen Nenner: "DE: RTL II FHD", "RTLZWEI (Schweiz)" und "rtl2_deutschland" sind derselbe Sender.
 * Im Zweifel lieber kein Treffer: Ein falsches Programm ist schlimmer als keines.
 */
object GuideNames {
    private val brackets = Regex("""\([^)]*\)|\[[^\]]*\]""")
    private val split = Regex("""[^\p{L}\d+]+""")
    private val countries = setOf("hd", "de", "ger", "deu", "deutschland", "germany", "german", "ch", "schweiz", "suisse", "at", "austria", "oesterreich", "dach", "int")
    private val filler = setOf("tv", "fernsehen", "channel", "fs")
    private val publics = setOf("wdr", "ndr", "mdr", "swr", "br", "hr", "rbb", "sr")
    private val privates = setOf("rtl", "sat1")
    private val regions = setOf(
        "nord", "sued", "west", "ost", "bw", "rp", "nds", "mv", "sh", "hh", "nrw", "koeln", "aachen", "bielefeld", "bonn", "dortmund", "duisburg", "duesseldorf", "essen",
        "muenster", "siegen", "wuppertal", "niedersachsen", "hamburg", "schleswig", "holstein", "mecklenburg", "vorpommern", "bremen", "sachsen", "anhalt",
        "thueringen", "bayern", "hessen", "berlin", "brandenburg", "baden", "wuerttemberg", "wuertemberg", "rheinland", "pfalz", "saarland", "saar",
    )
    private val aliases = mapOf(
        "ard" to "daserste", "arddaserste" to "daserste", "ard1" to "daserste", "1daserste" to "daserste", "n24" to "welt", "weltn24" to "welt", "n24welt" to "welt", "weltdoku" to "n24doku",
        "arted" to "arte", "artedeutsch" to "arte", "euronewsd" to "euronews", "euronewsdeutsch" to "euronews", "kinderkanal" to "kika", "kikaardzdf" to "kika", "bralpha" to "ardalpha",
        "1festival" to "one", "1extra" to "tagesschau24", "tagesschau" to "tagesschau24", "dsf" to "sport1", "eurosport" to "eurosport1", "rtlnitro" to "nitro", "rtl+" to "rtlup",
        "rtlii" to "rtl2", "rtlsuper" to "superrtl", "superrtltoggo" to "superrtl", "discoverychannel" to "discovery", "nick" to "nickelodeon", "nickcc+1" to "nickelodeon", "nickcc" to "nickelodeon",
        "sport1+" to "sportdigital1+", "sportdigital" to "sportdigitalfussball", "geo" to "geotelevision", "geotv" to "geotelevision", "sky1" to "skyone", "disneytv" to "disneychannel", "disney" to "disneychannel",
        "tntserie" to "warnertvserie", "tntfilm" to "warnertvfilm", "tntcomedy" to "warnertvcomedy", "skysportformel1" to "skysportf1", "skysportformula1" to "skysportf1", "skybundesliga" to "skysportbundesliga",
        "skysportbundesliga1" to "skysportbundesliga", "bluezoomd" to "bluezoom", "automotorsport" to "automotorundsport", "cnn" to "cnninternational", "curiositychannelpoweredbyspiegel" to "curiositychannel", "spiegeltvwissen" to "curiositychannel",
        "anixeserie" to "anixe", "motorvision" to "motorvision+", "motorvisiontv" to "motorvision+",
    )
    private val longRegions = listOf("schleswig holstein" to "sh", "mecklenburg vorpommern" to "mv", "baden wuerttemberg" to "bw", "rheinland pfalz" to "rp", "niedersachsen" to "nds", "hamburg" to "hh")
    private val augsburg = Regex("""(?<![\p{L}\d])a[. ]tv(?![\p{L}\d])""")

    /** Kennungen fremder Sender in den Quellen, die heißen wie deutsche, z. B. "Focus" aus Italien. */
    private val namesakes = setOf("focus", "focus_it", "super!", "super_it", "tv8", "tv8-mont-blanc", "boing", "iris", "nove", "nove_it", "k2", "k2_it", "nick", "motorvision_int", "red_bull_tv_eu_int", "dmaxitalia", "dmax_uk", "challenge_uk", "quest_uk")
    fun isNamesake(sourceId: String) = sourceId in namesakes

    class Keys(val exact: String, val loose: String?)

    fun keys(name: String): Keys {
        val plain = brackets.replace(Names.clean(name.replace('_', ' ')), " ").lowercase()
            .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replace("sat.1", "sat1").replace("sat 1", "sat1").replace(augsburg, "augsburgtv")
        val all = split.split(plain).filter { it.isNotEmpty() }
        if (all.isEmpty()) return Keys("", null)
        val named = all.filterNot { it in countries }.ifEmpty { all }
        val words = if (named[0] !in publics) named else longRegions.fold(named.joinToString(" ")) { s, (long, short) -> s.replace(long, short) }.split(' ')
        val exact = join(words)
        val core = words.filterNot { it in filler }
        val rest = core.drop(1)
        val loose = when {
            core.isEmpty() -> null
            core[0] in publics || core[0] in privates && rest.isNotEmpty() -> core[0].takeIf { rest.all(regions::contains) }
            else -> join(core).takeIf { it != exact && it.length >= 3 && it.any(Char::isLetter) }
        }
        return Keys(exact, loose)
    }

    /** "DasErste.de" → wie "Das Erste" */
    fun keysOfId(id: String) = keys(id.replace(Regex("""\.[A-Za-z]{2}$"""), "").replace('.', ' '))

    private fun join(words: List<String>): String {
        val key = words.joinToString("") { when (it) { "ii" -> "2"; "iii" -> "3"; else -> it } }
            .replace("eins", "1").replace("zwei", "2").replace("sieben", "7").replace("plus", "+")
        return aliases[key] ?: key
    }
}
