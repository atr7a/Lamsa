package com.lamsa.agent.workspace

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectRegistryTest {

    private class InMemoryPrefs : SharedPreferences {
        private val map = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = defValue
        override fun getLong(key: String?, defValue: Long): Long = defValue
        override fun getFloat(key: String?, defValue: Float): Float = defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(k: String?, v: String?) = apply { if (k != null) map[k] = v }
            override fun putStringSet(k: String?, v: MutableSet<String>?) = this
            override fun putInt(k: String?, v: Int) = this
            override fun putLong(k: String?, v: Long) = this
            override fun putFloat(k: String?, v: Float) = this
            override fun putBoolean(k: String?, v: Boolean) = this
            override fun remove(k: String?) = apply { map.remove(k) }
            override fun clear() = apply { map.clear() }
            override fun commit(): Boolean = true
            override fun apply() {}
        }
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test
    fun createsListsAndDeletesProjects() {
        val registry = ProjectRegistry(InMemoryPrefs())
        assertTrue(registry.projects().isEmpty())

        val saf = registry.createProject("MyApp", ProjectRegistry.KIND_SAF, "content://tree/primary%3AMyApp")
        val posix = registry.createProject("  ", ProjectRegistry.KIND_POSIX, "/storage/emulated/0/AndroidApp/")
        assertEquals(2, registry.projects().size)
        assertEquals("MyApp", saf.name)
        assertEquals("saf", saf.kind)
        assertEquals("posix", posix.kind)
        assertEquals("Project", posix.name)
        assertEquals("/storage/emulated/0/AndroidApp/", posix.path)

        registry.deleteProject(saf.id)
        assertEquals(listOf(posix), registry.projects())
        registry.deleteProject(posix.id)
        assertTrue(registry.projects().isEmpty())
    }

    @Test
    fun createNormalizesUnknownKindToSaf() {
        val registry = ProjectRegistry(InMemoryPrefs())
        val project = registry.createProject("X", "bogus", "content://tree/x")
        assertEquals("saf", project.kind)
    }

    @Test
    fun projectsSurviveReparseFromSamePrefs() {
        val prefs = InMemoryPrefs()
        val registry = ProjectRegistry(prefs)
        val created = registry.createProject("A", ProjectRegistry.KIND_POSIX, "/tmp/a")
        assertEquals(listOf(created), ProjectRegistry(prefs).projects())
    }

    @Test
    fun sourcesAddRemoveAndDeleteCascade() {
        val registry = ProjectRegistry(InMemoryPrefs())
        val project = registry.createProject("P", ProjectRegistry.KIND_POSIX, "/tmp/p")
        val doc = registry.addSource(project.id, ProjectRegistry.KIND_DOC, "spec.md", "/tmp/p/spec.md")
        val link = registry.addSource(project.id, ProjectRegistry.KIND_LINK, "docs", "https://docs.example.com")
        registry.addSource("other", ProjectRegistry.KIND_REPO, "repo", "https://github.com/x/y")

        assertEquals(listOf(doc, link), registry.sources(project.id))
        assertEquals(1, registry.sources("other").size)

        registry.removeSource(doc.id)
        assertEquals(listOf(link), registry.sources(project.id))

        registry.deleteProject(project.id)
        assertTrue(registry.sources(project.id).isEmpty())
        assertEquals(1, registry.sources("other").size)
    }

    @Test
    fun sourceLabelAndKindFallbacks() {
        val registry = ProjectRegistry(InMemoryPrefs())
        val project = registry.createProject("P", ProjectRegistry.KIND_POSIX, "/tmp/p")
        val source = registry.addSource(project.id, "", "  ", "")
        assertEquals("Source", source.label)
        assertEquals("doc", source.kind)
        assertEquals("", source.detail)
    }

    @Test
    fun corruptStoredJsonYieldsEmpty() {
        val prefs = InMemoryPrefs()
        prefs.edit().putString("sidebar_projects", "not json").commit()
        prefs.edit().putString("sidebar_project_sources", "{bad").commit()
        val registry = ProjectRegistry(prefs)
        assertTrue(registry.projects().isEmpty())
        assertTrue(registry.sources("p").isEmpty())
    }

    @Test
    fun chatsUnderMatchesSafExactlyAndPosixByPrefix() {
        val safProject = SidebarProject("p1", "Saf", "saf", "content://tree/primary%3AMyApp", 1L)
        val posixProject = SidebarProject("p2", "Posix", "posix", "/storage/emulated/0/App", 2L)
        val bindings = listOf(
            1L to ChatWorkspaceBinding(1L, "MyApp", "content://tree/primary%3AMyApp"),
            2L to ChatWorkspaceBinding(2L, "Sub", "/storage/emulated/0/App/module/core"),
            3L to ChatWorkspaceBinding(3L, "Other", "content://tree/primary%3AOther"),
            4L to ChatWorkspaceBinding(4L, "Similar", "/storage/emulated/0/Apple"),
        )
        assertEquals(listOf(1L), ProjectRegistry.chatsUnder(safProject, bindings))
        assertEquals(listOf(2L), ProjectRegistry.chatsUnder(posixProject, bindings))
    }

    @Test
    fun matchesRejectsBlankBindings() {
        val project = SidebarProject("p", "P", "posix", "/tmp/p", 1L)
        assertFalse(ProjectRegistry.matches(project, ChatWorkspaceBinding(1L, "x", "  ")))
    }

    @Test
    fun posixBindingUsesFolderName() {
        val prefs = InMemoryPrefs()
        val store = ChatWorkspaceBindingStore(prefs)
        val binding = store.bindPosix(7L, "/storage/emulated/0/MyAndroidApp")
        assertEquals("MyAndroidApp", binding.displayName)
        assertEquals("/storage/emulated/0/MyAndroidApp", binding.treeUri)
        assertEquals("MyAndroidApp", store.getBinding(7L)?.displayName)
        assertEquals(listOf(7L to binding), store.allBindings())
    }

    @Test
    fun allBindingsEmptyWhenNothingStored() {
        assertTrue(ChatWorkspaceBindingStore(InMemoryPrefs()).allBindings().isEmpty())
        assertNull(ChatWorkspaceBindingStore(InMemoryPrefs()).getBinding(1L))
        assertTrue(ProjectRegistry.newId("proj").startsWith("proj-"))
    }
}
