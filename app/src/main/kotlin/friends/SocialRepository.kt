package app.stepduel.friends

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import app.stepduel.challenges.Challenge
import app.stepduel.challenges.Kind
import app.stepduel.challenges.Metric
import app.stepduel.challenges.Progress
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Filter
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class Me(val uid: String, val name: String)
data class Friend(val uid: String, val name: String)
data class FriendRequest(val id: String, val from: Friend, val to: Friend)
enum class AddResult { SENT, NOW_FRIENDS, NOT_FOUND, YOURSELF, ALREADY_FRIENDS }

/** Everything online. Null from [create] means this build has no Firebase project yet. */
class SocialRepository private constructor(private val context: Context) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    private fun current(): Me? = auth.currentUser?.let { Me(it.uid, it.displayName?.takeIf(String::isNotBlank)?.take(40) ?: "Player") }
    val me: Flow<Me?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(current()) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    fun meNow(): Me? = current()

    suspend fun signIn(activity: Context) {
        auth.signInWithCredential(googleCredential(activity)).await()
    }

    private suspend fun googleCredential(activity: Context) = run {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(context.getString(id)).build()).build()
        val result = CredentialManager.create(activity).getCredential(activity, request)
        GoogleAuthProvider.getCredential(GoogleIdTokenCredential.createFrom(result.credential.data).idToken, null)
    }

    suspend fun signOut() {
        auth.signOut()
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }

    /** Makes sure this account has a profile, and returns its friend code. */
    suspend fun ensureProfile(): String {
        val me = checkNotNull(current())
        val user = db.document("users/${me.uid}")
        user.get().await().getString("code")?.let { return it }
        repeat(5) {
            val code = newFriendCode()
            if (!db.document("friendCodes/$code").get().await().exists()) {
                db.batch()
                    .set(user, mapOf("name" to me.name, "code" to code, "badges" to emptyList<String>()))
                    .set(db.document("friendCodes/$code"), mapOf("uid" to me.uid, "name" to me.name))
                    .commit().await()
                return code
            }
        }
        error("No free friend code found")
    }

    fun friends(uid: String): Flow<List<Friend>> =
        db.collection("friendships").whereArrayContains("players", uid).snapshots().map { s ->
            s.documents.mapNotNull { d ->
                val other = d.strings("players").firstOrNull { it != uid } ?: return@mapNotNull null
                Friend(other, d.names()[other] ?: "?")
            }.sortedBy { it.name.lowercase() }
        }

    fun requests(uid: String): Flow<List<FriendRequest>> =
        db.collection("friendRequests").where(Filter.or(Filter.equalTo("from", uid), Filter.equalTo("to", uid)))
            .snapshots().map { s ->
                s.documents.map { d ->
                    FriendRequest(
                        d.id, Friend(d.getString("from").orEmpty(), d.getString("fromName").orEmpty()),
                        Friend(d.getString("to").orEmpty(), d.getString("toName").orEmpty()),
                    )
                }
            }

    suspend fun addByCode(code: String): AddResult {
        val me = checkNotNull(current())
        val found = db.document("friendCodes/$code").get(Source.SERVER).await()
        val other = Friend(found.getString("uid") ?: return AddResult.NOT_FOUND, found.getString("name").orEmpty())
        if (other.uid == me.uid) return AddResult.YOURSELF
        val mine = db.collection("friendships").whereArrayContains("players", me.uid).get().await()
        if (mine.documents.any { it.id == friendshipId(me.uid, other.uid) }) return AddResult.ALREADY_FRIENDS
        // If they already asked me, adding them back is the same as accepting.
        val theirs = db.collection("friendRequests").whereEqualTo("to", me.uid).get().await()
            .documents.firstOrNull { it.getString("from") == other.uid }
        if (theirs != null) { accept(FriendRequest(theirs.id, other, Friend(me.uid, me.name))); return AddResult.NOW_FRIENDS }
        db.document("friendRequests/${me.uid}_${other.uid}").set(
            mapOf("from" to me.uid, "to" to other.uid, "fromName" to me.name, "toName" to other.name),
        ).await()
        return AddResult.SENT
    }

    suspend fun accept(r: FriendRequest) {
        db.batch()
            .set(
                db.document("friendships/${friendshipId(r.from.uid, r.to.uid)}"),
                mapOf(
                    "players" to listOf(r.from.uid, r.to.uid).sorted(),
                    "names" to mapOf(r.from.uid to r.from.name, r.to.uid to r.to.name),
                ),
            )
            .delete(db.document("friendRequests/${r.id}")).commit().await()
    }

    suspend fun removeRequest(id: String) { db.document("friendRequests/$id").delete().await() }
    suspend fun removeFriend(uid: String) {
        db.document("friendships/${friendshipId(checkNotNull(current()).uid, uid)}").delete().await()
    }

    private fun mine(uid: String): Query = db.collection("challenges").whereArrayContains("players", uid)
    fun challenges(uid: String): Flow<List<Challenge>> = mine(uid).snapshots().map { it.toChallenges() }
    suspend fun challengesNow(uid: String): List<Challenge> = mine(uid).get(Source.SERVER).await().toChallenges()
    suspend fun incomingRequestsNow(uid: String): List<FriendRequest> =
        db.collection("friendRequests").whereEqualTo("to", uid).get(Source.SERVER).await().documents.map {
            FriendRequest(it.id, Friend(it.getString("from").orEmpty(), it.getString("fromName").orEmpty()), Friend(uid, ""))
        }

    suspend fun create(kind: Kind, metric: Metric, target: Int?, window: LongRange, rivals: List<Friend>): String {
        val me = checkNotNull(current())
        val doc = db.collection("challenges").document()
        doc.set(
            mapOf(
                "kind" to kind.name, "metric" to metric.name, "target" to target,
                "startMs" to window.first, "endMs" to window.last, "creator" to me.uid,
                "players" to listOf(me.uid) + rivals.map { it.uid },
                "names" to rivals.associate { it.uid to it.name } + (me.uid to me.name),
                "accepted" to listOf(me.uid), "declined" to emptyList<String>(), "progress" to emptyMap<String, Any>(),
            ),
        ).await()
        return doc.id
    }

    suspend fun answer(id: String, accept: Boolean) {
        val uid = checkNotNull(current()).uid
        db.document("challenges/$id").update(if (accept) "accepted" else "declined", FieldValue.arrayUnion(uid)).await()
    }

    suspend fun publish(id: String, p: Progress) {
        val uid = checkNotNull(current()).uid
        db.document("challenges/$id")
            .update("progress.$uid", mapOf("value" to p.value, "reachedAtMs" to p.reachedAtMs, "syncedMs" to p.syncedMs)).await()
    }

    suspend fun publishBadges(ids: Set<String>) {
        val uid = checkNotNull(current()).uid
        db.document("users/$uid").set(mapOf("badges" to ids.sorted()), SetOptions.merge()).await()
    }

    suspend fun badgesOf(uid: String): Set<String> = db.document("users/$uid").get().await().strings("badges").toSet()

    /** Removes the profile, code, friends and requests, and the name from old challenges, then the account itself. */
    suspend fun deleteAccount(activity: Context) {
        val user = checkNotNull(auth.currentUser)
        user.reauthenticate(googleCredential(activity)).await() // first, so nothing is half deleted if it fails
        val uid = user.uid
        val code = db.document("users/$uid").get().await().getString("code")
        val refs = db.collection("friendships").whereArrayContains("players", uid).get().await().documents +
            db.collection("friendRequests").where(Filter.or(Filter.equalTo("from", uid), Filter.equalTo("to", uid))).get().await().documents
        for (c in mine(uid).get().await().documents) c.reference.update("names.$uid", "—").await()
        for (d in refs) d.reference.delete().await()
        if (code != null) db.document("friendCodes/$code").delete().await()
        db.document("users/$uid").delete().await()
        user.delete().await()
        signOut()
    }

    private fun DocumentSnapshot.strings(field: String) = (get(field) as? List<*>).orEmpty().filterIsInstance<String>()
    private fun DocumentSnapshot.names() =
        (get("names") as? Map<*, *>).orEmpty().entries.associate { "${it.key}" to "${it.value}" }

    private fun QuerySnapshot.toChallenges() = documents.mapNotNull { d ->
        val progress = (d.get("progress") as? Map<*, *>).orEmpty().entries.associate { (uid, raw) ->
            val p = raw as? Map<*, *>
            fun long(key: String) = (p?.get(key) as? Number)?.toLong()
            "$uid" to Progress(long("value")?.toInt() ?: 0, long("reachedAtMs"), long("syncedMs") ?: 0)
        }
        Challenge(
            d.id, Kind.entries.firstOrNull { it.name == d.getString("kind") } ?: return@mapNotNull null,
            Metric.entries.firstOrNull { it.name == d.getString("metric") } ?: return@mapNotNull null,
            d.getLong("target")?.toInt(), d.getLong("startMs") ?: return@mapNotNull null, d.getLong("endMs") ?: return@mapNotNull null,
            d.getString("creator").orEmpty(), d.strings("players"), d.names(),
            d.strings("accepted").toSet(), d.strings("declined").toSet(), progress,
        )
    }

    companion object {
        fun create(context: Context): SocialRepository? =
            if (FirebaseApp.getApps(context).isEmpty()) null else SocialRepository(context.applicationContext)
    }
}
