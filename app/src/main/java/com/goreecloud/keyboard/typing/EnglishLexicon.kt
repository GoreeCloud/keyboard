package com.goreecloud.keyboard.typing

/**
 * Small, first-party English seed vocabulary. Order is authored priority, not
 * measured corpus frequency. No external corpus, model, or personal text.
 */
internal object EnglishLexicon {
    private val seed = """
        the to and a of in is it you that for on with this i be are have at
        not as we can he she they from or by an will my your all me one do
        if what about there so no time when up out who how more get has
        just like now know some people good other use work want new day
        first very need think make see go come take would could should
        hello thanks thank please welcome yes okay sure great well fine
        today tomorrow yesterday morning afternoon evening night week
        month year later soon before after again always never sometimes
        home house school office room door road street city state country
        friend family person name number phone email message text word
        right left next last start stop end open close send read write
        find look search help call tell ask answer talk say listen hear
        look see check try keep give bring leave turn move back forward
        small big large long short high low fast slow easy hard best
        better different same old young little much many most few less
        happy nice kind ready early late free busy clear clean safe
        true false real local online offline public private secure
        app keyboard input editor screen settings system language
        english sentence typing type typed letter symbol space delete
        key keys shift enter number numbers change switch select
        copy paste save share update install remove create build
        test tests testing code developer project plan feature
        document file folder task calendar contact note list
        music photo video camera sound voice image picture
        weather water food coffee tea breakfast lunch dinner
        place travel car walk run drive train bus airport
        book story game play learn learning study teach question
        because while where why which these those their them our
        his her its us than then also only even still here
        once twice each every both another else any anything
        something everything nothing someone everyone anyone
        possible really almost enough together away across between
        under over around inside outside without within through
        today tonight tomorrow meeting schedule available important
        information example problem solution service support account
        password permission privacy network connection internet
        download upload sync version release design theme color
        light dark simple standard custom personal general
        tablet mobile android device battery power memory
        working doing going coming making taking getting looking
        thinking seeing reading writing waiting sending receiving
        received sent done finished complete finished ready
        talk talked help helpful thank thankful welcome
        hope feel feeling love enjoy meet nice see
        sorry excuse great excellent perfect wonderful
        morning monday tuesday wednesday thursday friday saturday sunday
        january february march april may june july august september october november december
        zero two three four five six seven eight nine ten
        eleven twelve thirteen fourteen fifteen twenty thirty hundred
        every correct correction suggestion suggestions predict prediction
        language languages dictionary words typing engine
        accept decline confirm cancel continue retry undo redo
        empty full small medium large size layout window panel
        address location map directions appointment reminder
        team member group meeting note notes activity activities
        user users data access option options preference preferences
        setting settings change changes result results
        github kotlin compose native linux computer browser
        learn learned learning idea ideas purpose goal goals
        quality security speed accuracy performance reliable
    """.trimIndent()
    val words: List<String> = seed.split(Regex("\\s+")).distinct()
}
