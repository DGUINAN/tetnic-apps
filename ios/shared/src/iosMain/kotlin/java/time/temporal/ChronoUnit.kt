package java.time.temporal

import java.time.LocalDate

object ChronoUnit { object DAYS { fun between(a: LocalDate, b: LocalDate): Long = b.day - a.day } }
