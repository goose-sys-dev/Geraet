@file:OptIn(ExperimentalForeignApi::class)

package com.thequartzite.geraet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.interop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.SceneKit.SCNAntialiasingModeMultisampling4X
import platform.SceneKit.SCNLightingModelLambert
import platform.SceneKit.SCNCamera
import platform.SceneKit.SCNGeometry
import platform.SceneKit.SCNGeometryElement
import platform.SceneKit.SCNGeometryPrimitiveTypeTriangles
import platform.SceneKit.SCNGeometrySource
import platform.SceneKit.SCNGeometrySourceSemanticNormal
import platform.SceneKit.SCNGeometrySourceSemanticTexcoord
import platform.SceneKit.SCNGeometrySourceSemanticVertex
import platform.SceneKit.SCNLight
import platform.SceneKit.SCNLightTypeAmbient
import platform.SceneKit.SCNLightTypeDirectional
import platform.SceneKit.SCNMaterial
import platform.SceneKit.SCNNode
import platform.SceneKit.SCNScene
import platform.SceneKit.SCNVector3Make
import platform.SceneKit.SCNView
import platform.UIKit.UIColor
import platform.UIKit.UIImage

private fun FloatArray.toData(): NSData {
    val b = ByteArray(size * 4)
    for (i in indices) {
        val v = this[i].toRawBits()
        b[i * 4] = v.toByte(); b[i * 4 + 1] = (v shr 8).toByte(); b[i * 4 + 2] = (v shr 16).toByte(); b[i * 4 + 3] = (v shr 24).toByte()
    }
    return b.toNSData()
}

private fun IntArray.toData(): NSData {
    val b = ByteArray(size * 4)
    for (i in indices) {
        val v = this[i]
        b[i * 4] = v.toByte(); b[i * 4 + 1] = (v shr 8).toByte(); b[i * 4 + 2] = (v shr 16).toByte(); b[i * 4 + 3] = (v shr 24).toByte()
    }
    return b.toNSData()
}

private fun source(data: FloatArray, semantic: String?, comps: Long): SCNGeometrySource =
    SCNGeometrySource.geometrySourceWithData(data.toData(), semantic = semantic, vectorCount = data.size.toLong() / comps,
        floatComponents = true, componentsPerVector = comps, bytesPerComponent = 4, dataOffset = 0, dataStride = comps * 4)

/** Holds the SceneKit scene for one model and rebuilds geometry for animation frames. */
private class SceneHolder {
    val view = SCNView()
    var model: GltfModel? = null
    private val nodes = mutableListOf<SCNNode>()
    private val materials = mutableListOf<SCNMaterial>()
    private val elements = mutableListOf<SCNGeometryElement>()
    private val uvs = mutableListOf<SCNGeometrySource>()
    var clip = 0
    var playing = true
    var t0 = NSDate().timeIntervalSince1970
    var pausedAt = -1.0
    val cameraNode = SCNNode()

    init {
        view.allowsCameraControl = true
        view.autoenablesDefaultLighting = false
        view.antialiasingMode = SCNAntialiasingModeMultisampling4X
        view.scene = SCNScene()
        cameraNode.camera = SCNCamera().apply { fieldOfView = 40.0 }
        view.pointOfView = cameraNode
    }

    fun setBackground(c: Color) {
        view.backgroundColor = UIColor(red = c.red.toDouble(), green = c.green.toDouble(), blue = c.blue.toDouble(), alpha = 1.0)
    }

    fun show(m: GltfModel?) {
        if (m === model) return
        model = m
        val scene = SCNScene()
        nodes.clear(); materials.clear(); elements.clear(); uvs.clear()
        scene.rootNode.addChildNode(cameraNode)
        scene.rootNode.addChildNode(SCNNode().apply { light = SCNLight().apply { type = SCNLightTypeAmbient; intensity = 420.0 } })
        scene.rootNode.addChildNode(SCNNode().apply {
            light = SCNLight().apply { type = SCNLightTypeDirectional; intensity = 900.0 }
            eulerAngles = SCNVector3Make(-0.9f, 0.5f, 0f)
        })
        scene.rootNode.addChildNode(SCNNode().apply {
            light = SCNLight().apply { type = SCNLightTypeDirectional; intensity = 250.0 }
            eulerAngles = SCNVector3Make(-0.3f, 3.6f, 0f)
        })
        if (m != null) {
            val images = HashMap<Int, UIImage?>()
            val frame = m.frame(-1, 0f)
            m.prims.forEachIndexed { i, p ->
                val mat = SCNMaterial()
                mat.doubleSided = true
                mat.lightingModelName = SCNLightingModelLambert
                val img = p.image?.let { k -> images.getOrPut(k) { m.images.getOrNull(k)?.let { UIImage(data = it.toNSData()) } } }
                if (img != null) mat.diffuse.contents = img
                else mat.diffuse.contents = UIColor(red = p.color[0].toDouble(), green = p.color[1].toDouble(), blue = p.color[2].toDouble(),
                    alpha = p.color.getOrElse(3) { 1f }.toDouble())
                materials += mat
                elements += SCNGeometryElement.geometryElementWithData(p.indices.toData(), primitiveType = SCNGeometryPrimitiveTypeTriangles,
                    primitiveCount = (p.indices.size / 3).toLong(), bytesPerIndex = 4)
                uvs += source(p.uvs, SCNGeometrySourceSemanticTexcoord, 2)
                val node = SCNNode()
                node.geometry = geometry(i, frame[i].first, frame[i].second)
                nodes += node
                scene.rootNode.addChildNode(node)
            }
            val c = m.center; val r = m.radius
            cameraNode.position = SCNVector3Make(c[0] + r * 1.7f, c[1] + r * 0.7f, c[2] + r * 2.5f)
            cameraNode.camera?.zNear = (r * 0.02).toDouble(); cameraNode.camera?.zFar = (r * 60).toDouble()
            cameraNode.lookAt(SCNVector3Make(c[0], c[1], c[2]))
            view.defaultCameraController.target = SCNVector3Make(c[0], c[1], c[2])
            t0 = NSDate().timeIntervalSince1970
        }
        view.scene = scene
        view.pointOfView = cameraNode
    }

    private fun geometry(i: Int, pos: FloatArray, nrm: FloatArray): SCNGeometry {
        val g = SCNGeometry.geometryWithSources(listOf(source(pos, SCNGeometrySourceSemanticVertex, 3),
            source(nrm, SCNGeometrySourceSemanticNormal, 3), uvs[i]), elements = listOf(elements[i]))
        g.materials = listOf(materials[i])
        return g
    }

    fun tick() {
        val m = model ?: return
        val c = m.clips.getOrNull(clip) ?: return
        val now = NSDate().timeIntervalSince1970
        val t = (if (pausedAt >= 0) pausedAt else now - t0).toFloat() % c.length
        val f = m.frame(clip, t)
        f.forEachIndexed { i, (pos, nrm) -> nodes.getOrNull(i)?.geometry = geometry(i, pos, nrm) }
    }

    fun setPlaying(on: Boolean) {
        val now = NSDate().timeIntervalSince1970
        if (!on && pausedAt < 0) pausedAt = now - t0
        if (on && pausedAt >= 0) { t0 = now - pausedAt; pausedAt = -1.0 }
        playing = on
    }

    fun reset() {
        val m = model ?: return
        val c = m.center; val r = m.radius
        cameraNode.position = SCNVector3Make(c[0] + r * 1.7f, c[1] + r * 0.7f, c[2] + r * 2.5f)
        cameraNode.lookAt(SCNVector3Make(c[0], c[1], c[2]))
        view.pointOfView = cameraNode
    }
}

@Composable
actual fun ModelViewer(model: GltfModel?, clip: Int, playing: Boolean, resetKey: Int, background: Color, modifier: Modifier) {
    val holder = remember { SceneHolder() }
    LaunchedEffect(model) { holder.show(model) }
    LaunchedEffect(resetKey) { if (resetKey != 0) holder.reset() }
    LaunchedEffect(model, clip, playing) {
        holder.clip = clip
        holder.setPlaying(playing)
        if (model == null || model.clips.isEmpty()) return@LaunchedEffect
        holder.tick()
        while (playing) { delay(40); holder.tick() }
    }
    DisposableEffect(Unit) { onDispose { holder.view.scene = null } }
    UIKitView(factory = { holder.view }, modifier = modifier, update = { holder.setBackground(background) })
}
