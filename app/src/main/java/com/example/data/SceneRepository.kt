package com.example.data

import android.content.Context
import com.example.core.DefaultScenes
import com.example.core.FeatureSettings
import com.example.core.SceneConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedWorkspace(
    val scenes: List<SceneConfig>,
    val activeSceneId: String,
    val settings: FeatureSettings
)

/**
 * Local-only JSON file persistence for named scenes and feature module settings.
 */
class SceneRepository(context: Context) {
    private val workspaceFile = File(context.filesDir, "matrix_desk_workspace_v1.json")

    @Synchronized
    fun load(): PersistedWorkspace {
        if (!workspaceFile.exists()) {
            val defaultScene = DefaultScenes.createFirstLaunchDefaultScene()
            val initial = PersistedWorkspace(
                scenes = listOf(defaultScene),
                activeSceneId = defaultScene.id,
                settings = FeatureSettings()
            )
            save(initial)
            return initial
        }

        return try {
            val root = JSONObject(workspaceFile.readText(Charsets.UTF_8))
            val scenesArr = root.optJSONArray("scenes") ?: JSONArray()
            val parsedScenes = buildList {
                for (i in 0 until scenesArr.length()) {
                    val obj = scenesArr.optJSONObject(i) ?: continue
                    add(SceneConfig.fromJson(obj))
                }
            }.ifEmpty { listOf(DefaultScenes.createFirstLaunchDefaultScene()) }

            val activeId = root.optString("activeSceneId", parsedScenes.first().id)
            val resolvedActiveId = if (parsedScenes.any { it.id == activeId }) activeId else parsedScenes.first().id
            val settingsObj = root.optJSONObject("settings")
            val settings = if (settingsObj != null) FeatureSettings.fromJson(settingsObj) else FeatureSettings()

            PersistedWorkspace(
                scenes = parsedScenes,
                activeSceneId = resolvedActiveId,
                settings = settings
            )
        } catch (_: Exception) {
            val defaultScene = DefaultScenes.createFirstLaunchDefaultScene()
            PersistedWorkspace(
                scenes = listOf(defaultScene),
                activeSceneId = defaultScene.id,
                settings = FeatureSettings()
            )
        }
    }

    @Synchronized
    fun save(workspace: PersistedWorkspace) {
        try {
            val root = JSONObject().apply {
                put("version", 1)
                put("activeSceneId", workspace.activeSceneId)
                put("settings", workspace.settings.toJson())
                put("scenes", JSONArray().apply {
                    workspace.scenes.forEach { put(it.toJson()) }
                })
            }
            val tmpFile = File(workspaceFile.parentFile, "${workspaceFile.name}.tmp")
            tmpFile.writeText(root.toString(2), Charsets.UTF_8)
            tmpFile.renameTo(workspaceFile)
        } catch (_: Exception) {
            // Keep running gracefully even if disk write fails transiently
        }
    }
}
