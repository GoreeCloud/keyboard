package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeLexicon
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Words that people really send each other. The list that ships must not "fix" them into something else. */
class EverydayWordsTest {
    private val helper = WordHelper(File("src/main/assets/${SwipeLexicon.ASSET}").inputStream().use(SwipeLexicon::read))

    @Test fun everydayWordsAreLeftAlone() {
        val changed = WORDS.split(Regex("\\s+")).filter { it.isNotEmpty() }
            .mapNotNull { word -> helper.fix(word, sentenceStart = true)?.takeIf { !it.equals(word, ignoreCase = true) }?.let { "$word -> $it" } }
        assertEquals("changed by mistake", emptyList<String>(), changed)
    }

    private companion object {
        const val WORDS = """
            haha hahaha hehe hmm hmmm huh ugh yay aww ooh oops whoa wow yum yuck phew meh nah yup yep nope yeah
            pls plz thx ty np ppl btw idk imo omg lmk ttyl tbh fyi asap rn bc cuz tho kinda sorta gonna wanna gotta dunno lemme gimme
            hrs mins secs vs misc approx dept apt ave blvd pkg qty tbsp tsp lbs oz pics pic vid vids convo fave legit
            mom mommy momma dad daddy grandma grandpa nana auntie hubby kiddo kiddos bestie bro sis
            wifi bluetooth hotspot laptop login logout url pdf app apps emoji selfie podcast playlist screenshot screenshots
            github gmail youtube netflix hulu spotify roku alexa siri iphone ipad android linux ubuntu docker wordpress
            bbq tacos burrito ramen sushi smoothie latte frappe brunch leftovers snack snacks popsicle
            gym yoga cardio pilates carpool minivan daycare preschool homeschool toddler toddlers diaper diapers potty
            walmart costco target walgreens amazon ebay paypal
        """
    }
}
