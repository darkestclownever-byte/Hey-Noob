package com.ultrahacker.heynoob.save.cloud

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.ultrahacker.heynoob.logging.AppLogger
import com.ultrahacker.heynoob.save.SaveSystem
import com.ultrahacker.heynoob.save.model.PlayerProgress
import kotlinx.coroutines.tasks.await

/**
 * Real Cloud Save backend, implementing the [SaveSystem.CloudSaveMirror]
 * hook that already existed on SaveSystem but was never given a real
 * implementation (`cloudMirror` was always null, so push()/pull() were
 * declared but never actually happened).
 *
 * Mirrors PlayerProgress to Firestore at `saves/{uid}`, one document per
 * signed-in user. Requires:
 *  1. Firestore enabled in the Firebase console (Build > Firestore Database).
 *  2. Security rules restricting each doc to its own uid -- see the rule
 *     block in this file's KDoc, paste as-is into the Rules tab:
 *
 *     rules_version = '2';
 *     service cloud.firestore {
 *       match /databases/{database}/documents {
 *         match /saves/{uid} {
 *           allow read, write: if request.auth != null && request.auth.uid == uid;
 *         }
 *       }
 *     }
 *
 * Serializes through the same Gson instance SaveSystem already uses for
 * local storage (converted to a Map first) rather than relying on
 * Firestore's automatic POJO reflection -- PlayerProgress is an all-`val`
 * Kotlin data class, which is a known rough edge for Firestore's default
 * get/set-based object mapping. Going through Gson keeps the local and
 * cloud save formats identical by construction instead of by coincidence.
 */
class FirestoreCloudMirror(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : SaveSystem.CloudSaveMirror {

    private val gson = Gson()

    private fun docRef() = auth.currentUser?.uid?.let { uid -> db.collection("saves").document(uid) }

    /**
     * BUGFIX (crash: "java.lang.ClassCastException: java.lang.Double
     * cannot be cast to java.lang.Long"): push() previously did
     * `gson.fromJson(gson.toJson(snapshot), Map::class.java)` -- parsing
     * JSON into a RAW, untyped Map (no generic type info) makes Gson's
     * default behavior turn every single JSON number into a boxed
     * [Double], including PlayerProgress's many Int/Long fields and, most
     * dangerously, the values inside its `Map<String, Long>` fields
     * (levelBestTimeMs) and `Map<String, Int>` fields (levelBestDeaths).
     * That map was then written to Firestore as-is, so Firestore stored
     * every one of those numbers as a Firestore *double*, not an int64 --
     * permanently, until overwritten.
     *
     * On the next pull() (see below), Firestore hands back Double objects
     * for those fields. Kotlin's `Map<String, Long>` type is erased at
     * runtime -- nothing stops a map that's *declared* Map<String, Long>
     * from actually holding Double instances -- so the crash didn't
     * happen here, it happened later and elsewhere: the moment ordinary
     * code did real Long arithmetic on those values (e.g.
     * `minOf(x, y)` in SaveSystem.mergeProgress's per-level best-time/
     * best-deaths merge, run every time the app starts while signed in),
     * the JVM's implicit unboxing checkcast threw exactly this
     * ClassCastException -- crashing the whole app on startup, but only
     * for accounts whose cloud save had ever gone through the old push().
     *
     * This also explains the *other* two symptoms reported alongside the
     * crash: a merge that throws partway through never finishes, so
     * whichever field (daily reward timestamp, currentLevel/furthestLevel)
     * was supposed to be reconciled that run stays stuck on a stale value
     * instead of being corrected.
     *
     * Fix: walk the JSON tree by hand instead of parsing into a raw Map,
     * so every JSON number is written to Firestore as a real [Long] when
     * it has no fractional part (which every field in PlayerProgress
     * always does) and a [Double] only when it genuinely has one.
     */
    override suspend fun push(snapshot: PlayerProgress): Boolean {
        val ref = docRef() ?: return false
        return try {
            @Suppress("UNCHECKED_CAST")
            val map = jsonElementToFirestoreValue(gson.toJsonTree(snapshot)) as Map<String, Any?>
            ref.set(map).await()
            true
        } catch (t: Throwable) {
            AppLogger.e("Cloud save push failed", t)
            false
        }
    }

    /**
     * See [push] for the full explanation. This half fixes pull() so that
     * even a document some OLDER, buggy version of the app already wrote
     * with corrupted (double-typed) numbers gets healed on read, instead
     * of only preventing new corruption going forward: [nativeToJsonElement]
     * coerces any whole-number Double coming back from Firestore into a
     * Long-valued JsonPrimitive before Gson ever parses it into the
     * typed PlayerProgress class, so PlayerProgress's Map<String, Long>/
     * Map<String, Int> fields are guaranteed to actually contain
     * Long/Int instances at runtime, not just be declared as such.
     */
    override suspend fun pull(): PlayerProgress? {
        val ref = docRef() ?: return null
        return try {
            val snap = ref.get().await()
            val data = if (snap.exists()) snap.data else null
            data?.let { gson.fromJson(nativeToJsonElement(it), PlayerProgress::class.java) }
        } catch (t: Throwable) {
            AppLogger.e("Cloud save pull failed", t)
            null
        }
    }

    /**
     * Converts a Gson [JsonElement] tree (from `gson.toJsonTree(snapshot)`)
     * into plain Kotlin objects safe to hand to Firestore's `set()`.
     * Unlike `gson.fromJson(json, Map::class.java)` (the untyped/raw parse
     * this file used to use), every WHOLE-NUMBER value here becomes a real
     * [Long], not a [Double] -- see [push]'s KDoc for why that distinction
     * matters.
     */
    private fun jsonElementToFirestoreValue(element: JsonElement): Any? = when {
        element.isJsonNull -> null
        element.isJsonObject -> element.asJsonObject.entrySet()
            .associate { (k, v) -> k to jsonElementToFirestoreValue(v) }
        element.isJsonArray -> element.asJsonArray.map { jsonElementToFirestoreValue(it) }
        element.isJsonPrimitive -> {
            val p = element.asJsonPrimitive
            when {
                p.isBoolean -> p.asBoolean
                p.isNumber -> {
                    val d = p.asDouble
                    if (!d.isNaN() && !d.isInfinite() && d == Math.floor(d)) d.toLong() else d
                }
                else -> p.asString
            }
        }
        else -> null
    }

    /**
     * Inverse direction, for [pull]: walks whatever Firestore handed back
     * (a plain Map<String, Any?> with Number/String/Boolean/List/Map
     * leaves) and rebuilds a [JsonElement] tree, coercing any WHOLE-NUMBER
     * Double back into a Long-valued JsonPrimitive first -- this is what
     * actually heals documents an older buggy build already wrote with
     * every number stored as a Firestore double.
     */
    private fun nativeToJsonElement(value: Any?): JsonElement = when (value) {
        null -> JsonNull.INSTANCE
        is Boolean -> JsonPrimitive(value)
        is Double -> if (!value.isNaN() && !value.isInfinite() && value == Math.floor(value)) {
            JsonPrimitive(value.toLong())
        } else {
            JsonPrimitive(value)
        }
        is Number -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        is Map<*, *> -> JsonObject().apply {
            value.forEach { (k, v) -> add(k.toString(), nativeToJsonElement(v)) }
        }
        is List<*> -> JsonArray().apply { value.forEach { add(nativeToJsonElement(it)) } }
        else -> JsonNull.INSTANCE
    }
}
