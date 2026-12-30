package kotlin.collections

import java.math.BigDecimal

/** Beside the other sumOf of Kotlin, as on Java; the result of the lambda chooses between them. */
@OptIn(kotlin.experimental.ExperimentalTypeInference::class)
@OverloadResolutionByLambdaReturnType
@kotlin.jvm.JvmName("sumOfBigDecimal")
inline fun <T> Iterable<T>.sumOf(selector: (T) -> BigDecimal): BigDecimal { var s = BigDecimal.ZERO; for (x in this) s = s.add(selector(x)); return s }
