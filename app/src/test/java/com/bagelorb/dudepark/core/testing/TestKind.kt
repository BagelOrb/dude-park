package com.bagelorb.dudepark.core.testing

/**
 * The kinds of tests, as JUnit categories. Every test class has exactly one, `@Category(TestKind.Logic::class)`, so that one
 * kind can be run apart from the others; `scripts/check-test-kinds.py` checks it.
 */
object TestKind {
    /** Plain code over values, files and fakes, without Android. */
    interface Logic

    /** A ViewModel on fakes, through its state, without Android. */
    interface ViewModel

    /** Real Android classes in Robolectric, without a database or a screen. */
    interface Android

    /** A real Room or SQLite database: repositories, migrations, backup and import. */
    interface Database

    /** A composable that is shown, read, touched or drawn. */
    interface Screen

    /** Many made-up or real tracks or days, scored or timed: the slow ones. */
    interface Simulation
}
