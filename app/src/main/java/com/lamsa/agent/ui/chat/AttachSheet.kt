package com.lamsa.agent.ui.chat

import com.lamsa.agent.i18n.tr
import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.chat.AttachmentFiles
import com.lamsa.agent.chat.AttachmentKind
import com.lamsa.agent.cards.VideoCard
import com.lamsa.agent.ui.cards.VideoCardView
import com.lamsa.agent.files.AttachmentStore
import com.lamsa.agent.ui.theme.PuIcons
import com.lamsa.agent.ui.theme.pu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What the tiles of the attach sheet do; see [rememberAttachActions]. */
class AttachActions(
    val camera: () -> Unit,
    val album: () -> Unit,
    val video: () -> Unit,
    val screen: () -> Unit,
    val file: () -> Unit,
    val folder: () -> Unit = {},
    val project: () -> Unit = {},
    /** True while picked items are being copied in. */
    val busy: () -> Boolean,
)

/** The pickers belong to the activity. Each launch holds the draft that will receive its result. */
@Composable
internal fun rememberAttachActions(vm: ChatViewModel, paneState: ChatPaneState): AttachActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { AttachmentStore(context) }
    val importingDrafts = remember { mutableStateListOf<AttachmentDraft>() }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val convId = com.lamsa.agent.app.AppGraph.shownConversation ?: 0L
            val binding = com.lamsa.agent.workspace.ChatWorkspaceBindingStore(context).bindFolder(convId, treeUri)
            paneState.attachOpen = false
            toast(if (com.lamsa.agent.i18n.Lang.arabic) "تم ربط مجلد العمل: ${binding.displayName}" else "Workspace folder linked: ${binding.displayName}")
        }
    }

    fun importing(draft: AttachmentDraft, block: suspend () -> List<Attachment>) {
        scope.launch {
            importingDrafts.add(draft)
            try {
                val added = block()
                if (added.isNotEmpty()) {
                    val visible = vm.attachmentDraft() === draft
                    if (visible) paneState.attachOpen = false
                    val extra = vm.attachTo(draft, added)
                    if (extra.isNotEmpty()) {
                        store.discard(extra)
                        if (visible) toast(tr("Up to ${Attachment.MAX_PER_MESSAGE} at a time, so ${extra.size} left out"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(tr("Couldn't attach"))
            } finally {
                importingDrafts.remove(draft)
            }
        }
    }

    fun images(draft: AttachmentDraft, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val take = uris.take(draft.room)
        if (take.size < uris.size) toast(FULL)
        importing(draft) {
            take.mapNotNull { store.importImage(it) }.also { if (it.size < take.size) toast(tr("Couldn't read the photo")) }
        }
    }

    val many = rememberAttachmentPicker(ActivityResultContracts.PickMultipleVisualMedia(Attachment.MAX_PER_CATEGORY), vm, ::images)
    val one = rememberAttachmentPicker(ActivityResultContracts.PickVisualMedia(), vm) { draft, uri -> images(draft, listOfNotNull(uri)) }
    val videoPicker = rememberAttachmentPicker(ActivityResultContracts.PickVisualMedia(), vm) { draft, uri ->
        if (uri != null) importing(draft) {
            when (val result = store.importVideo(uri)) {
                is AttachmentStore.Result.Added -> result.attachments.also { result.notice?.let(::toast) }
                is AttachmentStore.Result.Refused -> emptyList<Attachment>().also { toast(result.message) }
            }
        }
    }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberAttachmentPicker(ActivityResultContracts.TakePicture(), vm) { draft, saved ->
        val file = shot?.let(::File) ?: return@rememberAttachmentPicker
        shot = null
        if (!saved) {
            file.delete()
            return@rememberAttachmentPicker
        }
        importing(draft) { listOfNotNull(store.importCameraShot(file)).also { if (it.isEmpty()) toast(tr("Couldn't read the photo")) } }
    }
    val document = rememberAttachmentPicker(ActivityResultContracts.OpenDocument(), vm) { draft, uri ->
        if (uri == null) return@rememberAttachmentPicker
        importing(draft) {
            when (val r = store.importDocument(uri)) {
                is AttachmentStore.Result.Added -> r.attachments.also { r.notice?.let(::toast) }
                is AttachmentStore.Result.Refused -> emptyList<Attachment>().also { toast(r.message) }
            }
        }
    }

    fun ifRoom(block: (AttachmentDraft) -> Unit) {
        val draft = vm.attachmentDraft()
        if (draft.room <= 0) toast(FULL) else block(draft)
    }

    return remember(store) {
        AttachActions(
            camera = {
                ifRoom { draft ->
                    val (file, uri) = store.cameraTarget()
                    shot?.let { File(it).delete() }
                    shot = file.path
                    try {
                        camera(draft, uri)
                    } catch (e: ActivityNotFoundException) {
                        shot = null
                        file.delete()
                        toast(tr("No camera app found"))
                    }
                }
            },
            album = {
                ifRoom { draft ->
                    val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    if (draft.room >= 2) many(draft, request) else one(draft, request)
                }
            },
            video = {
                ifRoom { draft ->
                    videoPicker(draft, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                }
            },
            screen = {
                ifRoom { draft ->
                    importing(draft) {
                        when (val r = store.recentScreen()) {
                            is AttachmentStore.Result.Added -> r.attachments
                            is AttachmentStore.Result.Refused -> emptyList<Attachment>().also { toast(r.message) }
                        }
                    }
                }
            },
            file = {
                ifRoom { draft ->
                    try {
                        document(draft, DOCUMENT_TYPES)
                    } catch (e: ActivityNotFoundException) {
                        toast(tr("No file app found"))
                    }
                }
            },
            folder = {
                try {
                    pickFolder.launch(null)
                } catch (_: ActivityNotFoundException) {
                    toast(tr("No folder picker available"))
                }
            },
            busy = { vm.attachmentDraft() in importingDrafts },
        )
    }
}

@Composable
private fun <I, O> rememberAttachmentPicker(
    contract: ActivityResultContract<I, O>,
    vm: ChatViewModel,
    onResult: (AttachmentDraft, O) -> Unit,
): (AttachmentDraft, I) -> Unit {
    var launchedFor by remember { mutableStateOf<AttachmentDraft?>(null) }
    val launcher = rememberLauncherForActivityResult(contract) { result ->
        val draft = launchedFor ?: vm.attachmentDraft()
        launchedFor = null
        onResult(draft, result)
    }
    return remember(launcher) {
        { draft, input ->
            launchedFor = draft
            try {
                launcher.launch(input)
            } catch (e: ActivityNotFoundException) {
                launchedFor = null
                throw e
            }
        }
    }
}

private val FULL get() = tr("You can attach up to ${Attachment.MAX_PER_MESSAGE} at a time")

private val DOCUMENT_TYPES = arrayOf(
    "text/*", "application/pdf", "application/json", "application/xml", "application/octet-stream",
)

/**
 * The composer's + sheet. Renders a clean horizontal scrollable row of actions with distinct icons.
 */
@Composable
fun AttachSheet(
    actions: AttachActions,
    modifier: Modifier = Modifier,
    onDictate: (() -> Unit)? = null,
    onProject: (() -> Unit)? = null,
) {
    val c = pu
    val ar = com.lamsa.agent.i18n.Lang.arabic
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(18.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onDictate != null) AttachTile(PuIcons.Mic, tr("Voice"), onDictate)
        AttachTile(PuIcons.Camera, tr("Camera"), actions.camera)
        AttachTile(PuIcons.Photo, tr("Album"), actions.album)
        AttachTile(PuIcons.Video, if (ar) "فيديو" else "Video", actions.video)
        AttachTile(PuIcons.File, tr("File"), actions.file)
        AttachTile(PuIcons.Folder, if (ar) "مجلد" else "Folder", actions.folder)
        if (onProject != null) {
            AttachTile(PuIcons.Project, if (ar) "مشروع" else "Project", onProject)
        }
    }
}

@Composable
private fun AttachTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = pu
    Column(
        modifier
            .width(74.dp)
            .height(68.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.sunken)
            .border(1.dp, c.lineSoft, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = c.primary, modifier = Modifier.size(20.dp))
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The draft's attachments above the composer; each can be removed. */
@Composable
fun PendingAttachments(list: List<Attachment>, busy: Boolean, onRemove: (Attachment) -> Unit, modifier: Modifier = Modifier) {
    val c = pu
    LazyRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.id }) { a ->
            Box(Modifier.padding(top = 6.dp, end = 6.dp)) {
                if (a.kind == AttachmentKind.IMAGE) {
                    AttachmentImage(a, Modifier.size(64.dp), RoundedCornerShape(12.dp))
                } else if (a.kind == AttachmentKind.VIDEO) {
                    VideoAttachmentPreview(a, Modifier.widthIn(max = 260.dp))
                } else {
                    FileChip(a.name.orEmpty(), Modifier.height(64.dp).widthIn(max = 180.dp))
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 0.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(c.primary)
                        .clickable(role = Role.Button, onClick = { onRemove(a) })
                        .semantics { contentDescription = tr("Remove attachment") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(PuIcons.Close, null, tint = c.onPrimary, modifier = Modifier.size(12.dp))
                }
            }
        }
        if (busy) {
            item(key = "busy") {
                Box(
                    Modifier.padding(top = 6.dp).size(64.dp).clip(RoundedCornerShape(12.dp)).background(c.sunken),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("…", fontSize = 15.sp, color = c.textSub)
                }
            }
        }
    }
}

/** A text file as a chip: file icon and name. */
@Composable
fun FileChip(name: String, modifier: Modifier = Modifier) {
    val c = pu
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(PuIcons.File, null, tint = c.textSub, modifier = Modifier.size(18.dp))
        Text(name, fontSize = 13.5.sp, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A stored app-private video attachment with the same in-chat Media3 player used by video cards. */
@Composable
internal fun VideoAttachmentPreview(attachment: Attachment, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val file = remember(attachment.file) {
        AttachmentFiles.resolve(attachment, File(context.filesDir, AttachmentFiles.DIR))
    }
    if (file == null || !file.exists()) {
        FileChip(attachment.name ?: tr("Missing video"), modifier.height(64.dp).widthIn(max = 220.dp))
        return
    }
    VideoCardView(
        card = VideoCard(
            title = attachment.name ?: tr("Attached video"),
            uri = Uri.fromFile(file).toString(),
            subtitle = attachment.mimeType,
        ),
        onAction = {},
        modifier = modifier,
    )
}

/** A stored attachment image, cropped to fill; a plain tile with the photo icon while loading or once gone. */
@Composable
fun AttachmentImage(attachment: Attachment, modifier: Modifier, shape: RoundedCornerShape, maxEdge: Dp = 176.dp) {
    val c = pu
    val px = with(LocalDensity.current) { maxEdge.roundToPx() }
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, attachment.file, px) {
        val file = AttachmentFiles.resolve(attachment, File(context.filesDir, AttachmentFiles.DIR)) ?: return@produceState
        value = withContext(Dispatchers.IO) { AttachmentStore.thumbnail(file.path, px)?.asImageBitmap() }
    }
    val label = attachment.name ?: tr("Attached photo")
    Box(
        modifier.clip(shape).background(c.sunken).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(PuIcons.Photo, null, tint = c.textSub, modifier = Modifier.size(22.dp))
        }
    }
}

/** The photos and files of a user message, right-aligned above its bubble. */
@Composable
fun UserAttachments(list: List<Attachment>) {
    val images = list.filter { it.kind == AttachmentKind.IMAGE }
    val videos = list.filter { it.kind == AttachmentKind.VIDEO }
    val files = list.filter { it.kind != AttachmentKind.IMAGE && it.kind != AttachmentKind.VIDEO }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (images.size == 1) {
            AttachmentImage(images[0], Modifier.size(176.dp, 140.dp), RoundedCornerShape(16.dp))
        } else if (images.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(images, key = { it.id }) { a ->
                    AttachmentImage(a, Modifier.size(76.dp), RoundedCornerShape(12.dp), maxEdge = 76.dp)
                }
            }
        }
        videos.forEach { VideoAttachmentPreview(it, Modifier.widthIn(max = 320.dp)) }
        for (f in files) FileChip(f.name.orEmpty(), Modifier.widthIn(max = 260.dp).heightIn(min = 44.dp))
    }
}
