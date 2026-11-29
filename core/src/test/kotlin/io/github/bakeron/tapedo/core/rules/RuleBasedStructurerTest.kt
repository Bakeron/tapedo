package io.github.bakeron.tapedo.core.rules

import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.core.model.Priority
import io.github.bakeron.tapedo.core.model.ShoppingGroup
import io.github.bakeron.tapedo.core.time.EpochDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedStructurerTest {

    private val rules = RuleBasedStructurer()

    // 2026-10-31 is a Saturday.
    private val saturday = 20_757L
    private val now = 0L

    @Test
    fun `epoch day constant really is a Saturday`() {
        // 0 = Monday ... 5 = Saturday; next Saturday is a full week ahead.
        assertEquals(saturday + 7, rules.nextWeekday(saturday, 5))
        assertEquals(saturday + 2, rules.nextWeekday(saturday, 0))
    }

    @Test
    fun `plain sentence becomes one note titled with its first sentence`() {
        val cards = rules.structure("Film o kosmosie był świetny. Polecił go Marek.", saturday, now)
        assertEquals(1, cards.size)
        assertEquals("Film o kosmosie był świetny", cards[0].title)
        assertEquals(NoteType.NOTE, cards[0].type)
        assertEquals(Priority.MEDIUM, cards[0].priority)
    }

    @Test
    fun `sentence starting with an action is a task`() {
        assertEquals(NoteType.TASK, rules.classify("Zadzwonić do dentysty"))
        assertEquals(NoteType.TASK, rules.classify("muszę oddać książki do biblioteki"))
        assertEquals(NoteType.TASK, rules.classify("call the plumber"))
        assertEquals(NoteType.TASK, rules.classify("w piątek oddać raport")) // due date makes it a task
        // Nouns and numbers ending in "ć" are not verbs.
        assertEquals(NoteType.NOTE, rules.classify("Część rzeczy jest w piwnicy"))
        assertEquals(NoteType.NOTE, rules.classify("Radość z małych rzeczy"))
    }

    @Test
    fun `idea and event are recognised`() {
        assertEquals(NoteType.IDEA, rules.classify("Pomysł: aplikacja do podlewania kwiatów"))
        assertEquals(NoteType.IDEA, rules.classify("what if we painted the fence green"))
        assertEquals(NoteType.EVENT, rules.classify("Spotkanie z Anią w kawiarni"))
        assertEquals(NoteType.EVENT, rules.classify("we wtorek o 10 dentysta"))
    }

    @Test
    fun `event gets the hour, idea never gets a due date`() {
        val event = rules.structure("Jutro o 10:30 wizyta u dentysty", saturday, now).single()
        assertEquals(NoteType.EVENT, event.type)
        assertEquals(10 * 60 + 30, event.timeMinutes)
        assertEquals(saturday + 1, event.dueEpochDay)

        val idea = rules.structure("Pomysł na jutro: piknik nad jeziorem", saturday, now).single()
        assertEquals(NoteType.IDEA, idea.type)
        assertNull(idea.dueEpochDay)
    }

    @Test
    fun `hours in different spoken forms`() {
        assertEquals(10 * 60, rules.detectTime("o 10"))
        assertEquals(19 * 60, rules.detectTime("o 7 wieczorem"))
        assertEquals(2 * 60, rules.detectTime("lot o 2 w nocy"))
        assertEquals(23 * 60, rules.detectTime("o 11 w nocy"))
        assertEquals(0, rules.detectTime("o 12 w nocy"))
        assertEquals(9 * 60 + 15, rules.detectTime("o godzinie 9.15"))
        assertEquals(21 * 60, rules.detectTime("dinner at 9pm"))
        assertEquals(0, rules.detectTime("12 am"))
        assertEquals(14 * 60 + 5, rules.detectTime("start 14:05"))
        assertNull(rules.detectTime("o 25"))
        assertNull(rules.detectTime("kup 2 litry mleka"))
    }

    @Test
    fun `a word starting with am or pm is not an hour`() {
        assertNull(rules.detectTime("weź 2 ampułki leku"))
        assertNull(rules.detectTime("9 amazing views"))
        assertEquals(NoteType.NOTE, rules.classify("Weź 2 ampułki leku"))
        assertEquals(9 * 60, rules.detectTime("lekarz 9 a.m."))
    }

    @Test
    fun `o with a count of things is not an hour`() {
        val sentences = listOf(
            "pamiętaj o 2 rzeczach",
            "zapytaj o 3 bilety",
            "kup o 2 więcej",
            "Pamiętaj o 5 zdjęciach do dowodu",
            "nie zapomnij o 3 fakturach",
            "Chodzi o 2 rzeczy",
            "Przesunąć termin o 2 dni",
            "Przedłużyć umowę o 3 miesiące",
            "Obniżka o 20%",
            "Podwyżka o 5 zł",
        )
        for (s in sentences) {
            assertNull(s, rules.detectTime(s))
            val cards = rules.structure(s, saturday, now)
            assertTrue(s, cards.none { it.type == NoteType.EVENT || it.timeMinutes != null })
        }
        // A real hour in the same kind of sentence still counts.
        assertEquals(9 * 60, rules.detectTime("pamiętaj o 2 rzeczach, spotkanie o 9"))
        assertEquals(17 * 60, rules.detectTime("zapytaj o bilety o 17"))
    }

    @Test
    fun `event chosen by hand takes the hour from the whole recording`() {
        val event = rules.structure("jutro o 9 dentysta", saturday, now, NoteType.EVENT).single()
        assertEquals(NoteType.EVENT, event.type)
        assertEquals(9 * 60, event.timeMinutes)
        assertEquals(saturday + 1, event.dueEpochDay)
    }

    @Test
    fun `shopping words produce a shopping list with shop sections`() {
        val cards = rules.structure("Kup mleko, chleb, pomidory i papier toaletowy", saturday, now)
        val list = cards.single()
        assertEquals(NoteType.SHOPPING, list.type)
        assertEquals(listOf("Mleko", "Chleb", "Pomidory", "Papier toaletowy"), list.items.map { it.text })
        assertEquals(
            listOf(ShoppingGroup.DAIRY, ShoppingGroup.BAKERY, ShoppingGroup.PRODUCE, ShoppingGroup.HOUSEHOLD),
            list.items.map { it.group },
        )
    }

    @Test
    fun `longer stems win when grouping`() {
        assertEquals(ShoppingGroup.HOUSEHOLD, ShoppingGroups.groupOf("Serwetki"))
        assertEquals(ShoppingGroup.DAIRY, ShoppingGroups.groupOf("Ser żółty"))
        assertEquals(ShoppingGroup.PRODUCE, ShoppingGroups.groupOf("Winogrona"))
        assertEquals(ShoppingGroup.DRINKS, ShoppingGroups.groupOf("Wino czerwone"))
        assertEquals(ShoppingGroup.HOUSEHOLD, ShoppingGroups.groupOf("Pasta do zębów"))
        assertEquals(ShoppingGroup.OTHER, ShoppingGroups.groupOf("Prezent dla Oli"))
    }

    @Test
    fun `spices get their own section, the vegetable pepper stays in produce`() {
        for (spice in listOf("Oregano", "Bazylia", "Kurkuma", "Cynamon", "Sól", "Pieprz czarny", "Papryka słodka", "Liść laurowy", "Ziele angielskie")) {
            assertEquals(spice, ShoppingGroup.SPICES, ShoppingGroups.groupOf(spice))
        }
        assertEquals(ShoppingGroup.PRODUCE, ShoppingGroups.groupOf("Papryka czerwona"))
        assertEquals(ShoppingGroup.DRINKS, ShoppingGroups.groupOf("Herbata ziołowa"))
        assertEquals(ShoppingGroup.PRODUCE, ShoppingGroups.groupOf("Vegetables"))
    }

    @Test
    fun `the order of spoken items does not change their sections`() {
        val one = rules.structure("Kup burak, papier toaletowy, oregano, mleko", saturday, now).single()
        val two = rules.structure("Kup mleko, oregano, papier toaletowy, burak", saturday, now).single()
        assertEquals(one.items.associate { it.text to it.group }, two.items.associate { it.text to it.group })
    }

    @Test
    fun `list words produce a checklist titled before the colon`() {
        val list = rules.structure("Lista na wyjazd: ręczniki, krem i ładowarka", saturday, now).single()
        assertEquals(NoteType.CHECKLIST, list.type)
        assertEquals("Lista na wyjazd", list.title)
        assertEquals(listOf("Ręczniki", "Krem", "Ładowarka"), list.items.map { it.text })
        assertTrue(list.items.all { it.group == null })
    }

    @Test
    fun `mixed recording gives a task and a shopping list`() {
        val cards = rules.structure(
            "Jutro oddać raport szefowi. Zakupy: jajka, pomidory oraz kawa.",
            saturday, now,
        )
        assertEquals(2, cards.size)
        assertEquals(NoteType.TASK, cards[0].type)
        assertEquals("Jutro oddać raport szefowi", cards[0].title)
        assertEquals(NoteType.SHOPPING, cards[1].type)
        assertEquals("Zakupy", cards[1].title)
        assertEquals(listOf("Jajka", "Pomidory", "Kawa"), cards[1].items.map { it.text })
    }

    @Test
    fun `shopping word without items is a task`() {
        assertEquals(NoteType.TASK, rules.structure("muszę zrobić zakupy", saturday, now).single().type)
    }

    @Test
    fun `chosen type makes one card of that type`() {
        val text = "Kup mleko. Jutro zadzwonić do mamy."
        assertEquals(NoteType.NOTE, rules.structure(text, saturday, now, NoteType.NOTE).single().type)
        assertEquals(NoteType.IDEA, rules.structure(text, saturday, now, NoteType.IDEA).single().type)

        val task = rules.structure(text, saturday, now, NoteType.TASK).single()
        assertEquals(NoteType.TASK, task.type)
        assertEquals(saturday + 1, task.dueEpochDay)
    }

    @Test
    fun `chosen list type without list words lists every phrase`() {
        val list = rules.structure("ręczniki, krem do opalania i ładowarka", saturday, now, NoteType.CHECKLIST).single()
        assertEquals(listOf("Ręczniki", "Krem do opalania", "Ładowarka"), list.items.map { it.text })
        assertEquals("Lista", list.title)

        val shopping = rules.structure("mleko i chleb", saturday, now, NoteType.SHOPPING).single()
        assertEquals(NoteType.SHOPPING, shopping.type)
        assertEquals(listOf(ShoppingGroup.DAIRY, ShoppingGroup.BAKERY), shopping.items.map { it.group })
    }

    @Test
    fun `english shopping list works too`() {
        val cards = rules.structure("buy milk, eggs and bread", saturday, now)
        assertEquals(listOf("Milk", "Eggs", "Bread"), cards.single().items.map { it.text })
    }

    @Test
    fun `urgent words raise priority, not-urgent lowers it`() {
        assertEquals(Priority.HIGH, rules.detectPriority("to jest pilne"))
        assertEquals(Priority.HIGH, rules.detectPriority("Bardzo WAŻNE spotkanie"))
        assertEquals(Priority.HIGH, rules.detectPriority("urgent: call back"))
        assertEquals(Priority.LOW, rules.detectPriority("to nie pilne, kiedyś"))
        assertEquals(Priority.LOW, rules.detectPriority("no rush"))
        assertEquals(Priority.MEDIUM, rules.detectPriority("zwykła notatka"))
        // A negated priority word is low, not high.
        for (s in listOf("to nie jest pilne", "nie pilna sprawa", "nie pilnie", "nie ważne", "not that urgent", "not important")) {
            assertEquals(s, Priority.LOW, rules.detectPriority(s))
        }
    }

    @Test
    fun `an hour with a colon is not a list heading`() {
        val list = rules.structure("Lista na wyjazd: ręczniki, pociąg o 7:30", saturday, now).single()
        assertEquals("Lista na wyjazd", list.title)
        assertEquals(listOf("Ręczniki", "Pociąg o 7:30"), list.items.map { it.text })

        val shopping = rules.structure("Kup kwiaty, odbiór o 17:30", saturday, now).single()
        assertEquals("Zakupy", shopping.title)
        assertEquals(listOf("Kwiaty", "Odbiór o 17:30"), shopping.items.map { it.text })
    }

    @Test
    fun `a decimal comma stays inside one item`() {
        val list = rules.structure("Kup 1,5 kg ziemniaków i mleko", saturday, now).single()
        assertEquals(listOf("1,5 kg ziemniaków", "Mleko"), list.items.map { it.text })
    }

    @Test
    fun `priority words inside longer words are ignored`() {
        // "ważne" must not match inside "nieważne"... which actually means "unimportant".
        assertEquals(Priority.MEDIUM, rules.detectPriority("nieważne co"))
    }

    @Test
    fun `priority words set the priority but stay out of the title`() {
        val urgent = rules.structure("Pilne zadzwonić do hydraulika jutro", saturday, now).single()
        assertEquals("Zadzwonić do hydraulika jutro", urgent.title)
        assertEquals(Priority.HIGH, urgent.priority)
        assertEquals("Pilne zadzwonić do hydraulika jutro", urgent.body)

        val someday = rules.structure("kiedyś umyć okna w piwnicy", saturday, now).single()
        assertEquals("Umyć okna w piwnicy", someday.title)
        assertEquals(Priority.LOW, someday.priority)

        assertEquals("Oddać raport", rules.structure("oddać raport, nie pilne", saturday, now).single().title)
        assertEquals("Call the bank", rules.structure("urgent: call the bank", saturday, now).single().title)
        // Nothing but the priority word - keep what was said rather than an empty title.
        assertEquals("Pilne", rules.structure("pilne", saturday, now).single().title)
    }

    @Test
    fun `default priority comes from settings`() {
        val lowByDefault = RuleBasedStructurer(defaultPriority = Priority.LOW)
        assertEquals(Priority.LOW, lowByDefault.structure("coś tam", saturday, now).single().priority)
    }

    @Test
    fun `relative due dates`() {
        assertEquals(saturday, rules.detectDueDay("zrobić dziś", saturday))
        assertEquals(saturday + 1, rules.detectDueDay("Jutro rano", saturday))
        assertEquals(saturday + 2, rules.detectDueDay("pojutrze wieczorem", saturday))
        assertEquals(saturday + 1, rules.detectDueDay("tomorrow at 9", saturday))
        assertNull(rules.detectDueDay("bez terminu", saturday))
    }

    @Test
    fun `calendar dates said anywhere in the recording`() {
        val oct25of2028 = EpochDays.fromCivil(2028, 10, 25)
        assertEquals(oct25of2028, rules.detectDueDay("25 październik 2028", saturday))
        assertEquals(oct25of2028, rules.detectDueDay("kino Helios, film o ogórku, 25 października 2028 o 18", saturday))
        assertEquals(EpochDays.fromCivil(2026, 11, 25), rules.detectDueDay("dentysta 25 listopada", saturday))
        // Already past this year - next year's.
        assertEquals(EpochDays.fromCivil(2027, 3, 1), rules.detectDueDay("1 marca", saturday))
        assertEquals(EpochDays.fromCivil(2026, 11, 25), rules.detectDueDay("meeting on November 25th", saturday))
        assertEquals(EpochDays.fromCivil(2026, 12, 3), rules.detectDueDay("3rd of December", saturday))
        assertEquals(EpochDays.fromCivil(2026, 11, 25), rules.detectDueDay("przegląd auta 25.11", saturday))
        assertEquals(EpochDays.fromCivil(2028, 10, 25), rules.detectDueDay("25.10.2028", saturday))
        assertNull(rules.detectDueDay("o 10.30 spotkanie", saturday))
        assertNull(rules.detectDueDay("kup 1.5 litra wody", saturday))
        assertNull(rules.detectDueDay("31 listopada", saturday))
    }

    @Test
    fun `in a few days or weeks`() {
        assertEquals(saturday + 7, rules.detectDueDay("oddać książkę za tydzień", saturday))
        assertEquals(saturday + 3, rules.detectDueDay("za 3 dni", saturday))
        assertEquals(saturday + 14, rules.detectDueDay("za dwa tygodnie", saturday))
        assertEquals(saturday + 14, rules.detectDueDay("in 2 weeks", saturday))
        assertEquals(saturday + 7, rules.detectDueDay("in a week", saturday))
    }

    @Test
    fun `hours said as words`() {
        assertEquals(10 * 60, rules.detectTime("spotkanie o dziesiątej"))
        assertEquals(19 * 60, rules.detectTime("o siódmej wieczorem"))
        assertEquals(21 * 60, rules.detectTime("o godzinie dwudziestej pierwszej"))
        assertEquals(12 * 60, rules.detectTime("obiad w południe"))
        assertEquals(0, rules.detectTime("start o północy"))
        assertNull(rules.detectTime("zapytaj o drugiej stronie umowy"))
    }

    @Test
    fun `thinking or talking about the second thing is no hour, unless a part of the day follows`() {
        assertNull(rules.detectTime("Myślę o drugiej pracy"))
        assertNull(rules.detectTime("rozmawialiśmy o trzeciej opcji"))
        assertNull(rules.detectTime("Mówiłem o piątej klasie"))
        assertEquals(2 * 60, rules.detectTime("mówiłem o drugiej w nocy"))
        assertEquals(14 * 60, rules.detectTime("rozmawiamy o drugiej po południu"))
        assertEquals(15 * 60, rules.detectTime("umówić się o piętnastej"))
    }

    @Test
    fun `minutes said as words after an hour said as a word`() {
        assertEquals(12 * 60 + 5, rules.detectTime("spotkanie o dwunastej pięć"))
        assertEquals(19 * 60 + 30, rules.detectTime("kino o siódmej trzydzieści wieczorem"))
        assertEquals(10 * 60 + 45, rules.detectTime("o dziesiątej czterdzieści pięć u dentysty"))
        assertEquals(8 * 60 + 15, rules.detectTime("o ósmej piętnaście"))
        assertEquals(2 * 60, rules.detectTime("o drugiej trzy bilety"))
    }

    @Test
    fun `a letter is no list - the word list alone does not make a checklist`() {
        val cards = rules.structure("Odebrać list polecony z poczty", saturday, now)
        assertEquals(NoteType.TASK, cards.single().type)
        assertEquals(NoteType.CHECKLIST, rules.structure("Lista: paszport, ładowarka", saturday, now).single().type)
    }

    @Test
    fun `a dotted number that is no date does not end the search for one`() {
        assertEquals(EpochDays.fromCivil(2027, 5, 12), rules.calendarDate("raport 10.30, termin 12.05", saturday))
    }

    @Test
    fun `an event with the date in the middle gets its date and hour`() {
        val event = rules.structure(
            "Kino Helios, film o ogórku, 25 października 2028 o 18, kupić bilety wcześniej",
            saturday, now, NoteType.EVENT,
        ).single()
        assertEquals(EpochDays.fromCivil(2028, 10, 25), event.dueEpochDay)
        assertEquals(18 * 60, event.timeMinutes)
    }

    @Test
    fun `weekday due dates point to the next such day`() {
        assertEquals(saturday + 6, rules.detectDueDay("w piątek", saturday))
        assertEquals(saturday + 4, rules.detectDueDay("we środę", saturday))
        assertEquals(saturday + 1, rules.detectDueDay("w niedzielę", saturday))
        assertEquals(saturday + 7, rules.detectDueDay("on saturday", saturday))
    }

    @Test
    fun `transcript without punctuation gets a capped title`() {
        val text = "trzeba pamiętać żeby zadzwonić do pana od ogrzewania i umówić przegląd pieca przed zimą"
        val title = rules.structure(text, saturday, now).single().title
        assertTrue(title.length <= 49)
        assertTrue(title.startsWith("Trzeba pamiętać"))
        assertTrue(title.endsWith("…"))
    }

    @Test
    fun `due and priority words after the list are not items`() {
        val cards = rules.structure("kup chleb i mleko na jutro", saturday, now)
        assertEquals(listOf("Chleb", "Mleko"), cards.single().items.map { it.text })
        assertEquals(saturday + 1, cards.single().dueEpochDay)
    }

    @Test
    fun `empty transcript gives no cards`() {
        assertTrue(rules.structure("   ", saturday, now).isEmpty())
    }
}
