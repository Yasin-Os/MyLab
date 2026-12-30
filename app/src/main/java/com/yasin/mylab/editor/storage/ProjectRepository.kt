package com.yasin.mylab.editor.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.yasin.mylab.editor.model.PainterProject
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class ProjectMeta(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val updatedAt: Long,
    val thumbPath: String
)

object ProjectRepository {

    private const val PROJECTS_DIR = "mylab_projects"

    private fun projectsDir(context: Context): File {
        val dir = File(context.filesDir, PROJECTS_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun listProjects(context: Context, query: String = ""): List<ProjectMeta> {
        val dir = projectsDir(context)
        val q = query.trim().lowercase()
        val metas = mutableListOf<ProjectMeta>()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".meta.json") } ?: return emptyList()
        for (file in files) {
            runCatching {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                val id = obj.optString("id")
                if (id.isNotEmpty() && File(dir, "$id.json").exists()) {
                    val meta = ProjectMeta(
                        id = id,
                        name = obj.optString("name", "Untitled Project"),
                        width = obj.optInt("width", 1080),
                        height = obj.optInt("height", 1080),
                        updatedAt = obj.optLong("updatedAt", file.lastModified()),
                        thumbPath = File(dir, "$id.jpg").absolutePath
                    )
                    if (q.isEmpty() ||
                        meta.name.lowercase().contains(q) ||
                        "${meta.width}x${meta.height}".contains(q)
                    ) {
                        metas.add(meta)
                    }
                }
            }
        }
        return metas.sortedByDescending { it.updatedAt }
    }

    fun saveProject(
        context: Context,
        project: PainterProject,
        name: String,
        thumbnail: Bitmap? = null,
        existingId: String? = null
    ): ProjectMeta? = runCatching {
        val dir = projectsDir(context)
        val id = existingId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val cleanName = name.trim().ifEmpty { "Untitled Project" }
        project.projectId = id
        project.projectName = cleanName

        val jsonFile = File(dir, "$id.json")
        jsonFile.writeText(ProjectStorage.projectToJson(project), Charsets.UTF_8)

        val thumbFile = File(dir, "$id.jpg")
        if (thumbnail != null) {
            val scaled = createThumbnail(thumbnail, 360)
            FileOutputStream(thumbFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (scaled !== thumbnail) scaled.recycle()
        }

        val now = System.currentTimeMillis()
        val meta = ProjectMeta(
            id = id,
            name = cleanName,
            width = project.width,
            height = project.height,
            updatedAt = now,
            thumbPath = thumbFile.absolutePath
        )
        writeMeta(dir, meta)
        meta
    }.getOrNull()

    fun loadProject(context: Context, id: String): Pair<ProjectMeta, PainterProject>? = runCatching {
        val dir = projectsDir(context)
        val jsonFile = File(dir, "$id.json")
        if (!jsonFile.exists()) return null
        val project = ProjectStorage.projectFromJson(jsonFile.readText(Charsets.UTF_8)) ?: return null
        val metaFile = File(dir, "$id.meta.json")
        val meta = if (metaFile.exists()) {
            val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
            ProjectMeta(
                id = id,
                name = obj.optString("name", project.projectName),
                width = obj.optInt("width", project.width),
                height = obj.optInt("height", project.height),
                updatedAt = obj.optLong("updatedAt", jsonFile.lastModified()),
                thumbPath = File(dir, "$id.jpg").absolutePath
            )
        } else {
            ProjectMeta(
                id = id,
                name = project.projectName,
                width = project.width,
                height = project.height,
                updatedAt = jsonFile.lastModified(),
                thumbPath = File(dir, "$id.jpg").absolutePath
            )
        }
        project.projectId = meta.id
        project.projectName = meta.name
        meta to project
    }.getOrNull()

    fun duplicateProject(context: Context, id: String): ProjectMeta? = runCatching {
        val loaded = loadProject(context, id) ?: return null
        val (origMeta, proj) = loaded
        val newId = UUID.randomUUID().toString()
        val newName = "${origMeta.name} (Copy)"
        val dir = projectsDir(context)

        val copyProj = proj.deepCopy().apply {
            projectId = newId
            projectName = newName
        }
        File(dir, "$newId.json").writeText(ProjectStorage.projectToJson(copyProj), Charsets.UTF_8)

        val srcThumb = File(dir, "$id.jpg")
        val dstThumb = File(dir, "$newId.jpg")
        if (srcThumb.exists()) {
            srcThumb.copyTo(dstThumb, overwrite = true)
        }

        val newMeta = ProjectMeta(
            id = newId,
            name = newName,
            width = copyProj.width,
            height = copyProj.height,
            updatedAt = System.currentTimeMillis(),
            thumbPath = dstThumb.absolutePath
        )
        writeMeta(dir, newMeta)
        newMeta
    }.getOrNull()

    fun renameProject(context: Context, id: String, newName: String): Boolean = runCatching {
        val loaded = loadProject(context, id) ?: return false
        val (meta, proj) = loaded
        val clean = newName.trim().ifEmpty { return false }
        val dir = projectsDir(context)
        proj.projectName = clean
        File(dir, "$id.json").writeText(ProjectStorage.projectToJson(proj), Charsets.UTF_8)
        writeMeta(dir, meta.copy(name = clean, updatedAt = System.currentTimeMillis()))
        true
    }.getOrDefault(false)

    fun deleteProject(context: Context, id: String): Boolean = runCatching {
        val dir = projectsDir(context)
        File(dir, "$id.json").delete()
        File(dir, "$id.meta.json").delete()
        File(dir, "$id.jpg").delete()
        true
    }.getOrDefault(false)

    fun loadThumbnailBitmap(thumbPath: String): Bitmap? {
        val f = File(thumbPath)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    fun createThumbnail(source: Bitmap, maxDim: Int = 360): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxDim) return source
        val scale = maxDim.toFloat() / longest.toFloat()
        val w = (source.width * scale).roundToInt().coerceAtLeast(1)
        val h = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    private fun writeMeta(dir: File, meta: ProjectMeta) {
        val obj = JSONObject().apply {
            put("id", meta.id)
            put("name", meta.name)
            put("width", meta.width)
            put("height", meta.height)
            put("updatedAt", meta.updatedAt)
        }
        File(dir, "${meta.id}.meta.json").writeText(obj.toString(), Charsets.UTF_8)
    }
}
