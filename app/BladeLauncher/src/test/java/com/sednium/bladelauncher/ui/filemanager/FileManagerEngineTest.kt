package com.sednium.bladelauncher.ui.filemanager

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileManagerEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createRenameAndDeleteFolderAndFile() = runBlocking {
        val root = tempFolder.newFolder("game")

        val folder = FileManagerEngine.createFolder(root, "mods").getOrThrow()
        assertTrue(folder.isDirectory)

        val file = FileManagerEngine.createFile(folder, "test.txt").getOrThrow()
        assertTrue(file.isFile)

        val renamed = FileManagerEngine.rename(file, "renamed.txt").getOrThrow()
        assertFalse(file.exists())
        assertTrue(renamed.exists())
        assertEquals("renamed.txt", renamed.name)

        val delResult = FileManagerEngine.deleteRecursive(listOf(folder))
        assertEquals(1, delResult.affectedCount)
        assertTrue(delResult.errors.isEmpty())
        assertFalse(folder.exists())
    }

    @Test
    fun validateNameRejectsTraversalAndEmpty() {
        assertTrue(runCatching { FileManagerEngine.validateName("") }.isFailure)
        assertTrue(runCatching { FileManagerEngine.validateName("..") }.isFailure)
        assertTrue(runCatching { FileManagerEngine.validateName("a/b") }.isFailure)
        assertTrue(runCatching { FileManagerEngine.validateName("a\\b") }.isFailure)
        assertEquals("mods", FileManagerEngine.validateName("  mods  "))
    }

    @Test
    fun listDirectorySortsFoldersFirstAndFiltersHiddenAndQuery() = runBlocking {
        val root = tempFolder.newFolder("sort_root")
        File(root, "zeta.txt").writeText("123456")
        File(root, "alpha.txt").writeText("12")
        File(root, ".secret.txt").writeText("hidden")
        File(root, "beta_dir").mkdirs()

        val defaultList = FileManagerEngine.listDirectory(
            dir = root,
            showHidden = false,
            sortBy = SortBy.NAME,
            ascending = true
        ).getOrThrow()
        assertEquals(listOf("beta_dir", "alpha.txt", "zeta.txt"), defaultList.map { it.name })

        val withHidden = FileManagerEngine.listDirectory(
            dir = root,
            showHidden = true,
            sortBy = SortBy.NAME,
            ascending = true
        ).getOrThrow()
        assertTrue(withHidden.any { it.name == ".secret.txt" })

        val bySizeDesc = FileManagerEngine.listDirectory(
            dir = root,
            showHidden = false,
            sortBy = SortBy.SIZE,
            ascending = false
        ).getOrThrow()
        assertEquals(listOf("beta_dir", "zeta.txt", "alpha.txt"), bySizeDesc.map { it.name })

        val filtered = FileManagerEngine.listDirectory(
            dir = root,
            showHidden = false,
            query = "ALP"
        ).getOrThrow()
        assertEquals(listOf("alpha.txt"), filtered.map { it.name })
    }

    @Test
    fun copyAndMoveConflictResolutions() = runBlocking {
        val srcDir = tempFolder.newFolder("src")
        val dstDir = tempFolder.newFolder("dst")
        val srcFile = File(srcDir, "config.cfg").apply { writeText("NEW_DATA") }
        val existingDst = File(dstDir, "config.cfg").apply { writeText("OLD_DATA") }

        // SKIP leaves existing untouched
        val skipRes = FileManagerEngine.copy(listOf(srcFile), dstDir, ConflictResolution.SKIP)
        assertEquals(0, skipRes.affectedCount)
        assertEquals(1, skipRes.skippedCount)
        assertEquals("OLD_DATA", existingDst.readText())

        // KEEP_BOTH creates numbered duplicate
        val keepRes = FileManagerEngine.copy(listOf(srcFile), dstDir, ConflictResolution.KEEP_BOTH)
        assertEquals(1, keepRes.affectedCount)
        assertEquals("OLD_DATA", existingDst.readText())
        val duplicate = File(dstDir, "config (1).cfg")
        assertTrue(duplicate.exists())
        assertEquals("NEW_DATA", duplicate.readText())

        // REPLACE overwrites destination
        val replaceRes = FileManagerEngine.move(listOf(srcFile), dstDir, ConflictResolution.REPLACE)
        assertEquals(1, replaceRes.affectedCount)
        assertFalse(srcFile.exists())
        assertEquals("NEW_DATA", existingDst.readText())
        assertEquals(1, replaceRes.moveRecords.size)
    }

    @Test
    fun cannotCopyOrMoveFolderIntoItself() = runBlocking {
        val parent = tempFolder.newFolder("parent")
        val child = File(parent, "child").apply { mkdirs() }

        val copyRes = FileManagerEngine.copy(listOf(parent), child, ConflictResolution.KEEP_BOTH)
        assertEquals(0, copyRes.affectedCount)
        assertEquals(1, copyRes.errors.size)

        val moveRes = FileManagerEngine.move(listOf(parent), child, ConflictResolution.KEEP_BOTH)
        assertEquals(0, moveRes.affectedCount)
        assertEquals(1, moveRes.errors.size)
    }

    @Test
    fun compressAndExtractZipRoundTrip() = runBlocking {
        val work = tempFolder.newFolder("zip_work")
        val sub = File(work, "pack").apply { mkdirs() }
        File(sub, "hello.txt").writeText("hello blade launcher")
        val standalone = File(work, "options.txt").apply { writeText("fov:0.5") }

        val zipFile = File(work, "bundle.zip")
        FileManagerEngine.compressToZip(listOf(sub, standalone), zipFile).getOrThrow()
        assertTrue(zipFile.exists() && zipFile.length() > 0L)

        val outDir = tempFolder.newFolder("zip_out")
        val extractRes = FileManagerEngine.extractZip(zipFile, outDir, ConflictResolution.REPLACE).getOrThrow()
        assertEquals(2, extractRes.affectedCount)
        assertEquals("hello blade launcher", File(outDir, "pack/hello.txt").readText())
        assertEquals("fov:0.5", File(outDir, "options.txt").readText())
    }

    @Test
    fun extractZipBlocksZipSlip() = runBlocking {
        val work = tempFolder.newFolder("zip_slip")
        val evilZip = File(work, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escaped.txt"))
            zos.write("pwned".toByteArray())
            zos.closeEntry()
        }

        val target = File(work, "safe_out").apply { mkdirs() }
        val result = FileManagerEngine.extractZip(evilZip, target, ConflictResolution.REPLACE)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertFalse(File(work.parentFile, "escaped.txt").exists())
    }

    @Test
    fun readTextSafeTailsLargeFileAndWritesNormalFile() = runBlocking {
        val dir = tempFolder.newFolder("text_io")
        val small = File(dir, "small.txt")
        FileManagerEngine.writeText(small, "line1\nline2").getOrThrow()
        val smallContent = FileManagerEngine.readTextSafe(small, maxBytes = 1024).getOrThrow()
        assertFalse(smallContent.truncated)
        assertEquals("line1\nline2", smallContent.text)

        val large = File(dir, "large.log")
        val payload = buildString {
            repeat(200) { i -> append("log line $i\n") }
        }
        large.writeText(payload)
        val tailed = FileManagerEngine.readTextSafe(large, maxBytes = 128).getOrThrow()
        assertTrue(tailed.truncated)
        assertTrue(tailed.text.contains("log line 199"))
        assertTrue(tailed.totalBytes > 128L)
    }

    @Test
    fun buildBreadcrumbsAndQuickShortcuts() {
        val root = tempFolder.newFolder("mc")
        val mods = File(root, "mods").apply { mkdirs() }
        val nested = File(mods, "disabled").apply { mkdirs() }

        val crumbs = FileManagerEngine.buildBreadcrumbs(root, nested)
        assertEquals(listOf("Game Dir", "mods", "disabled"), crumbs.map { it.label })

        val shortcuts = FileManagerEngine.buildQuickShortcuts(root)
        assertEquals("Game Dir", shortcuts.first().label)
        assertTrue(shortcuts.first { it.label == "mods" }.exists)
        assertFalse(shortcuts.first { it.label == "saves" }.exists)
    }
}
