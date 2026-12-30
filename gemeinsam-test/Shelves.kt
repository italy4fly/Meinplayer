package app.meinplayer

/** Ein grösseres Angebot mit Genres, wie es zu Hause wäre: Titel|Jahr|Kategorie|Genre|Bewertung. */
internal val MANY_FILMS = """
    Harry Potter und der Stein der Weisen|2001|26|Fantasy, Abenteuer|7.7
    Harry Potter und die Kammer des Schreckens|2002|26|Fantasy, Abenteuer|7.5
    Harry Potter und der Gefangene von Askaban|2004|26|Fantasy, Abenteuer|7.9
    Der Herr der Ringe: Die Gefährten|2001|26|Fantasy, Abenteuer|8.8
    Der Herr der Ringe: Die zwei Türme|2002|26|Fantasy, Abenteuer|8.7
    Fluch der Karibik|2003|26|Abenteuer, Fantasy|8.0
    Spider-Man: No Way Home|2021|26|Action, Science-Fiction|8.2
    X-Men|2000|26|Action, Science-Fiction|7.4
    Stirb langsam|1988|26|Action, Thriller|8.2
    Stirb langsam 2|1990|26|Action, Thriller|7.1
    Rocky II|1979|26|Drama, Sport|7.3
    Rocky|1976|26|Drama, Sport|8.1
    Fack ju Göhte|2013|24|Komödie|7.0
    Fack ju Göhte 2|2015|24|Komödie|6.2
    Willkommen bei den Hartmanns|2016|24|Komödie|6.6
    Keinohrhasen|2007|24|Komödie, Liebesfilm|6.6
    Honig im Kopf|2014|24|Tragikomödie|6.8
    Zwei glorreiche Halunken|1966|20|Western|8.8
    Spiel mir das Lied vom Tod|1968|20|Western|8.5
    Winnetou|1963|20|Western, Abenteuer|6.7
    Der Schatz im Silbersee|1962|20|Western, Abenteuer|6.8
    Sissi|1955|20|Historie, Romanze|6.9
    Schwarzwaldmädel|1950|20||5.9
    Die Mädels vom Immenhof|1955|20||6.4
    Die Geierwally|1956|20|Drama|5.6
    Der Förster vom Silberwald|1954|20||6.0
    Das Wirtshaus im Spessart|1958|20|Komödie|6.9
    Heidi|2015|23|Familie, Drama|7.4
    Pünktchen und Anton|1999|23|Familie|6.6
    Emil und die Detektive|2001|23|Familie, Krimi|6.2
    Ronja Räubertochter|1984|23|Fantasy, Familie|7.5
    Die unendliche Geschichte|1984|23|Fantasy, Abenteuer|7.4
    Känguru-Chroniken|2020|24|Komödie|5.4
    Das weisse Band|2009|21|Drama, Mystery|7.8
    Die Straße der Hoffnung|1996|21|Drama|6.1
    Drei Haselnüsse für Aschenbrödel|1973|23|Märchen|7.9
    Der kleine Lord|1980|24|Familie, Drama|7.6
    Kevin – Allein zu Haus|1990|24|Komödie, Familie|7.7
    Tatsächlich... Liebe|2003|24|Komödie, Romanze|7.6
    Titanic|1997|21|Drama, Romanze|7.9
    Forrest Gump|1994|21|Drama, Romanze|8.8
    Schindlers Liste|1993|21|Biografie, Drama, Historie|9.0
    Pulp Fiction|1994|25|Krimi, Drama|8.9
    Das Schweigen der Lämmer|1991|25|Krimi, Thriller|8.6
    Sieben|1995|25|Krimi, Mystery|8.6
    Basic Instinct|1992|25|Krimi, Thriller|7.1
    Der Name der Rose|1986|25|Krimi, Mystery|7.7
    Die üblichen Verdächtigen|1995|25|Krimi, Mystery|8.5
    Knives Out|2019|25|Krimi, Komödie|7.9
    Tödliches Rätsel|1992|25|Krimi|6.5
    Halloween|1978|25|Horror|7.7
    Der Exorzist|1973|25|Horror|8.1
    Conjuring|2013|25|Horror, Mystery|7.5
    Scream|1996|25|Horror, Mystery|7.4
    Es|2017|25|Horror|7.3
    Shining|1980|25|Horror|8.4
    Jurassic Park|1993|26|Abenteuer, Science-Fiction|8.2
    Matrix|1999|26|Action, Science-Fiction|8.7
    Matrix Reloaded|2003|26|Action, Science-Fiction|7.2
    Blade Runner 2049|2017|26|Science-Fiction, Drama|8.0
    Alien|1979|26|Horror, Science-Fiction|8.5
    Interstellar|2014|26|Abenteuer, Drama, Science-Fiction|8.6
    Zurück in die Zukunft|1985|26|Abenteuer, Komödie, Science-Fiction|8.5
    Ein Hund namens Beethoven|1992|23|Familie, Komödie|5.7
    Unsere Erde|2007|27|Dokumentation|7.9
    Die Reise der Pinguine|2005|27|Dokumentation, Familie|7.5
    Unser Universum|2018|27||8.1
    Der Vogelmensch|2016|21||6.9
    Flucht über den Pass|2012|21||7.0
    Das Wunder von Bern|2003|21|Drama, Sport|6.9
    1917|2019|21|Krieg, Drama|8.2
    2012|2009|26|Action, Science-Fiction|5.8
    M|1931|20|Krimi, Thriller|8.3
    Oh Boy|2012|21|Drama, Komödie|7.4
    Barbie|2023|24|Komödie, Abenteuer|6.9
    Oppenheimer|2023|24|Biografie, Drama|8.3
    Dune: Part Two|2024|24|Science-Fiction, Abenteuer|8.5
    Der Dieb der Farben|2024|24|Komödie, Krimi|7.2
    Ocean's Eleven|2001|25|Krimi, Thriller|7.7
    Mission: Impossible|1996|26|Action, Thriller|7.2
    Bibi & Tina|2014|23|Familie, Musical|5.1
    Bernd das Brot rettet Weihnachten|2010|24||6.0
    Buddenbrooks|2008|21|Drama|5.9
    Die Welle|2008|21|Drama, Thriller|7.6
    Der Baader Meinhof Komplex|2008|21|Biografie, Drama|7.3
    Kindergarten Cop|1990|24|Action, Komödie|6.2
    Ziemlich beste Freunde|2011|24|Biografie, Komödie, Drama|8.5
    Das Phantom der Oper|2004|21|Musical, Drama|7.2
    Der Pianist|2002|21|Biografie, Drama|8.5
    Tschick|2016|24|Komödie, Drama|7.0
    Dirty Dancing|1987|21|Drama, Romanze, Musik|7.0
""".trimIndent().lines().map { it.split('|') }
