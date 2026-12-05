package co.fallsoft.vipi

import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupApprovedRoster
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.groups.GroupSelection
import co.fallsoft.vipi.groups.objects
import co.fallsoft.vipi.groups.strictInt
import co.fallsoft.vipi.groups.uuid
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsMembershipTest {
    @Test
    fun sharedAuthenticatedMembershipFixtures() {
        val fixtures =
            checkNotNull(javaClass.getResourceAsStream("/groups/membership-vectors.json")) {
                    "Missing /groups/membership-vectors.json test fixture"
                }
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        val cases = JSONObject(fixtures).getJSONArray("cases").objects()
        assertTrue(cases.isNotEmpty())
        cases.forEach { fixture ->
            val name = fixture.getString("name")
            try {
                require(fixture.getBoolean("identity_pinned"))
                val group = fixture.uuid("group_id")
                val previous =
                    GroupApprovedRoster(
                        group,
                        fixture.strictInt("revision"),
                        fixture.getJSONArray("previous").objects().map(GroupApprovedPerson::parse),
                    )
                val transition = GroupRosterTransition.parse(fixture.getJSONObject("control"))
                val next =
                    transition.validated(group, previous, fixture.uuid("authenticated_actor"))
                assertFalse(name, fixture.has("error"))
                assertEquals(name, previous.revision + 1, next.revision)
                assertEquals(name, transition.members.toSet(), next.members.toSet())
            } catch (error: Exception) {
                assertTrue("Unexpected rejection: $name: $error", fixture.has("error"))
            }
        }
    }

    @Test
    fun selectionCountsCreatorAndRejectsSelf() {
        val account = UUID.randomUUID()
        val people = (0 until 15).map { UUID.randomUUID() }
        var selected = emptySet<UUID>()
        people.forEach { selected = GroupSelection.toggle(it, selected, account) }
        assertEquals(15, selected.size)
        assertThrows(IllegalArgumentException::class.java) {
            GroupSelection.toggle(UUID.randomUUID(), selected, account)
        }
        assertThrows(IllegalArgumentException::class.java) {
            GroupSelection.toggle(account, emptySet(), account)
        }
        assertEquals(14, GroupSelection.toggle(people.first(), selected, account).size)
    }
}
