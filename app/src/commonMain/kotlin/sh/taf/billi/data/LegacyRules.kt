package sh.taf.billi.data

import sh.taf.billi.data.sql.Sql
import sh.taf.billi.sync.SyncSchema

/**
 * Copies merchant renames and category rules from the tables Billi used before
 * smart rules. The old rows stay, so a backup from here still reads on the old
 * tables. Safe to run again: a copied rule keeps the old row's sync id, so it
 * is skipped once it exists, and once the user deleted it.
 *
 * Runs on open, after a restore and after a sync, since an old backup or a
 * device that hasn't updated can still bring in old rows.
 */
internal suspend fun importLegacyRules(db: Sql) {
    val known = db.rows("SELECT syncId FROM rules WHERE syncId IS NOT NULL").mapTo(HashSet()) { it.getString(0) }
    if (SyncSchema.isInstalled(db)) {
        db.rows("SELECT syncId FROM ${SyncSchema.TOMBSTONES} WHERE tableName = 'rules'").mapTo(known) { it.getString(0) }
    }
    var position = (db.long("SELECT MAX(position) FROM rules") ?: -1L) + 1
    suspend fun add(syncId: String, values: Map<String, Any?>) {
        if (!known.add(syncId)) return
        db.insert("rules", values + mapOf("syncId" to syncId, "position" to position++, "merchantMatch" to MerchantMatch.IS.id))
    }
    for (r in db.rows(
        "SELECT COALESCE(syncId, 'mr:' || lower(rawName)), rawName, displayName, createdAt, updatedAt FROM merchant_renames ORDER BY rawName"
    )) {
        add(
            r.getString(0),
            mapOf(
                "merchantText" to r.getString(1), "setName" to r.getString(2),
                "createdAt" to r.getString(3), "updatedAt" to r.getString(4)
            )
        )
    }
    for (r in db.rows(
        "SELECT COALESCE(syncId, 'mm:' || lower(merchantName)), merchantName, categoryName, categoryType, createdAt, updatedAt " +
            "FROM merchant_mappings ORDER BY merchantName"
    )) {
        add(
            r.getString(0),
            mapOf(
                "merchantText" to r.getString(1), "setCategoryName" to r.getString(2), "setCategoryType" to r.getString(3),
                "createdAt" to r.getString(4), "updatedAt" to r.getString(5)
            )
        )
    }
}
