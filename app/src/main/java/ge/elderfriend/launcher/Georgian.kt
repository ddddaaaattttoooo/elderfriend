package ge.elderfriend.launcher

/**
 * Georgian typed in Latin letters ("Gamarjoba, rogor xar") turned into Georgian. People and banks write k, t, p, ts
 * and ch for two letters each, so [WORDS] knows the common words and the rest follows the most usual spelling.
 */
object Georgian {
    private val WORDS = ("გამარჯობა გაგიმარჯოს როგორ კარგად კარგი ხარ ხართ ვარ ვართ არის არიან იყო იქნება დედა მამა ბებია ბებო ბაბუა პაპა შვილო შვილი " +
        "დიდი პატარა მადლობა გმადლობთ გთხოვთ გთხოვ მოვალ მოვდივარ მოდი მოდიხარ მოვედი წავედი წავალ მივდივარ სახლში სახლი დღეს ხვალ გუშინ ზეგ " +
        "საღამო დილა ღამე შუადღე მშვიდობისა მშვიდობით ნახვამდის მიყვარხარ მენატრები გკოცნი დამირეკე დამირეკ დაგირეკავ დარეკე ტელეფონი " +
        "ნომერი რამე რატომ როდის სადაა სად არა კი კაი აქ იქ ახლა ახლავე უკვე მალე მერე შემდეგ ძალიან გინდა მინდა უნდა შეგიძლია შემიძლია " +
        "საჭმელი ჭამე ჭამა წამალი წამლები ექიმი პური რძე წყალი ყველი ყველა ყველაფერი ფული ლარი თეთრი დოლარი ბავშვი ბავშვები სკოლა მანქანა " +
        "დაბადების დღე გილოცავ გილოცავთ ახალ წელს შობა აღდგომა თქვენ თქვენი თქვენს ჩვენ ჩვენი შენ შენი შენს ჩემი ჩემს ჩემო მისი იმის ესეც " +
        "ანგარიში ანგარიშზე ანგარიშიდან ბარათი ბარათით ბარათზე ბარათის თანხა გადახდა გადახდილია გადარიცხვა გადმორიცხვა ჩარიცხვა ჩაირიცხა ჩამოიჭრა ჩამოგეჭრათ " +
        "განაღდება ნაშთი ხელმისაწვდომი ბალანსი კოდი კოდს ერთჯერადი პაროლი არავის გაუზიაროთ გაანდოთ შეიყვანოთ სესხი სესხის პროცენტი ვალი დავალიანება ბანკი ბანკის " +
        "მომხმარებელი მომხმარებელო ტრანზაქცია შენაძენი ობიექტი თარიღი დრო საათი წუთი დღის თვის პენსია პენსიის საპენსიო სოციალური კომუნალური " +
        "ელექტროენერგია გაზი წყლის დენი დენის შეწყდება აღდგება გათიშვა დაფარეთ დაფარვა გადაიხადეთ გადასახდელი გადასახადი გადასახადის ჯარიმა ქვითარი " +
        "აქცია ფასდაკლება ფასი ფასად საჩუქარი მოიგეთ მოგება შეიძინეთ შეთავაზება უფასო ვადა ვადით დამატებითი ინფორმაცია ინფორმაციისთვის დარეკეთ გვეწვიეთ " +
        "ეწვიეთ მობრძანდით ჯავშანი დადასტურება დაადასტურეთ დადასტურდა შეკვეთა ამანათი კურიერი მიტანა მისამართი ფილიალი აფთიაქი კლინიკა ვიზიტი " +
        "პაკეტი ინტერნეტი წუთები ოპერატორი საქართველო თბილისი ქუთაისი ბათუმი ქალაქი ქუჩა ქართული ქართველი კიდევ კითხვა პასუხი პატივისცემით ტაქსი შეტყობინება შესრულდა " +
        "მზად ვიყავი იყავი ვიყავით მოგწერ მომწერე დაწერე დაგავიწყდა მოიტანე მოგიტან წამოიღე იყიდე ვიყიდე მოუტანე თუ რომ და არ რა ვის ვინ სამსახური სამუშაო " +
        "ერთად ერთი ორი სამი ოთხი ხუთი ექვსი შვიდი რვა ცხრა ათი დაელოდე გელოდები გელოდებით ველოდები კარი გასაღები ცუდად ცუდი ავად ჯანმრთელობა გაიხარე").split(' ')

    /** Never touched: brands and words that are English in Georgian messages too. */
    private val KEEP = setOf("visa", "mastercard", "amex", "whatsapp", "viber", "facebook", "messenger", "google", "apple", "pay", "sms", "pin", "ok",
        "online", "bolt", "wolt", "glovo", "tbc", "bog", "liberty", "credo", "basisbank", "internetbank", "mobilebank", "app", "store", "play")

    /** Letters that Latin spelling mixes up share one class, so "tanxa", "tankha" and "Tanxa" all find თანხა. */
    private fun same(c: Char): Char = when (c) {
        'ტ' -> 'თ'; 'ქ', 'ყ' -> 'კ'; 'ფ' -> 'პ'; 'წ' -> 'ც'; 'ჭ' -> 'ჩ'; 'ჟ' -> 'ჯ'; 'ღ' -> 'გ'; 'ძ' -> 'ზ'; else -> c
    }

    private fun key(s: String) = String(CharArray(s.length) { same(s[it]) })

    private val byKey: Map<String, String> by lazy { WORDS.asReversed().associateBy(::key) }

    private val PAIRS = mapOf("tch" to 'ჭ', "sh" to 'შ', "ch" to 'ჩ', "ts" to 'ც', "dz" to 'ძ', "gh" to 'ღ', "kh" to 'ხ', "zh" to 'ჟ')
    private val SINGLE = "abgdevztiklmnopjrsufqycwxh".toList().zip("აბგდევზთიკლმნოპჯრსუფქყცწხჰ".toList()).toMap()

    /** Georgian keyboard habits: inside a word a capital is another letter (Setyobineba -> შ). */
    private val CAPITAL = "TJRSCWZ".toList().zip("თჟღშჩჭძ".toList()).toMap()

    private fun letters(word: String): String {
        if (word.drop(1).any { it in CAPITAL } && word.any(Char::isLowerCase))
            return word.map { CAPITAL[it] ?: if (it == 't') 'ტ' else SINGLE[it.lowercaseChar()] ?: it }.joinToString("")
        val low = word.lowercase()
        val out = StringBuilder()
        var i = 0
        while (i < low.length) {
            val pair = PAIRS.entries.firstOrNull { low.startsWith(it.key, i) }
            out.append(pair?.value ?: SINGLE[low[i]] ?: low[i])
            i += pair?.key?.length ?: 1
        }
        return out.toString()
    }

    /** The known word [georgian] starts with; words under 4 letters must match whole. */
    private fun known(georgian: String): String? {
        val k = key(georgian)
        for (n in k.length downTo 1) {
            if (n < 4 && n != k.length) return null
            byKey[k.take(n)]?.let { return it }
            // other endings: ბარათი -> ბარათებს
            if (n >= 4) byKey[k.take(n) + "ი"]?.let { return it.dropLast(1) }
        }
        return null
    }

    private val TOKEN = Regex("""\S+""")
    private val WORD = Regex("""[A-Za-z]+""")

    /** Links, addresses, codes and amounts stay as they are. */
    private fun untouched(token: String) = token.any(Char::isDigit) || '@' in token || '/' in token ||
        Regex("""[A-Za-z]\.[A-Za-z]""").containsMatchIn(token)

    /** Null when [text] is not Georgian in Latin letters. [service] = from a bank or shop, where a capital mid-sentence is a name. */
    fun fromLatin(text: String, service: Boolean): String? {
        val tokens = TOKEN.findAll(text).map { it.value }.filterNot(::untouched).toList()
        val words = tokens.flatMap { t -> WORD.findAll(t).map { it.value } }
        val hits = words.count { it.lowercase() !in KEEP && known(letters(it)) != null }
        val longHits = words.count { it.length >= 4 && it.lowercase() !in KEEP && known(letters(it)) != null }
        if (longHits == 0 && hits < words.size || words.isEmpty() || hits * 3 < words.count { it.any(Char::isLowerCase) }.coerceAtLeast(1)) return null
        val shouting = words.none { it.any(Char::isLowerCase) }
        var start = true
        val out = TOKEN.replace(text) { m ->
            val token = m.value
            val first = start
            start = token.last() in ".!?:"
            if (untouched(token)) token else WORD.replace(token) { w ->
                val word = w.value
                val georgian = letters(if (shouting) word.lowercase() else word)
                val stem = known(georgian)
                val capitals = word.length > 1 && word.none(Char::isLowerCase)
                when {
                    word.lowercase() in KEEP -> word
                    capitals && !(shouting && stem != null) -> word
                    stem != null -> stem + georgian.drop(stem.length)
                    service && !first && word[0].isUpperCase() -> word
                    else -> georgian
                }
            }
        }
        return out.takeIf { it != text }
    }
}
