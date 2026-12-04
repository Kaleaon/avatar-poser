package app.avatarposer

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/**
 * RecyclerView adapter displaying character poses parsed from assets/poses.json
 * along with generated skeletal preview thumbnails and a favorite toggle.
 */
class PoseAdapter(
    private val onPoseSelected: (MainActivity.PosePreset) -> Unit,
    private val onFavoriteToggled: (MainActivity.PosePreset) -> Unit
) : RecyclerView.Adapter<PoseAdapter.PoseViewHolder>() {

    private var poses: List<MainActivity.PosePreset> = emptyList()
    private var selectedPoseId: String = ""
    private var favoritePoseIds: Set<String> = emptySet()

    fun submitPoses(newPoses: List<MainActivity.PosePreset>) {
        poses = newPoses
        notifyDataSetChanged()
    }

    fun setFavoritePoseIds(newFavorites: Set<String>) {
        val previous = favoritePoseIds
        favoritePoseIds = HashSet(newFavorites)
        poses.forEachIndexed { index, pose ->
            val wasFav = previous.contains(pose.id)
            val isFav = favoritePoseIds.contains(pose.id)
            if (wasFav != isFav) {
                notifyItemChanged(index)
            }
        }
    }

    fun setSelectedPoseId(poseId: String): Int {
        val previousId = selectedPoseId
        if (previousId == poseId) return poses.indexOfFirst { it.id == poseId }
        selectedPoseId = poseId
        val prevIdx = poses.indexOfFirst { it.id == previousId }
        val nextIdx = poses.indexOfFirst { it.id == poseId }
        if (prevIdx >= 0) notifyItemChanged(prevIdx)
        if (nextIdx >= 0) notifyItemChanged(nextIdx)
        return nextIdx
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PoseViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pose, parent, false)
        return PoseViewHolder(view)
    }

    override fun onBindViewHolder(holder: PoseViewHolder, position: Int) {
        val pose = poses[position]
        holder.bind(
            pose = pose,
            isSelected = pose.id == selectedPoseId,
            isFavorite = favoritePoseIds.contains(pose.id),
            onPoseSelected = onPoseSelected,
            onFavoriteToggled = onFavoriteToggled
        )
    }

    override fun getItemCount(): Int = poses.size

    class PoseViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val card: View = itemView.findViewById(R.id.poseItemCard)
        private val thumbnailImage: ImageView = itemView.findViewById(R.id.poseThumbnail)
        private val nameText: TextView = itemView.findViewById(R.id.poseNameText)
        private val categoryText: TextView = itemView.findViewById(R.id.poseCategoryText)
        private val favoriteButton: ImageButton = itemView.findViewById(R.id.favoriteToggleButton)

        init {
            val thumbRadiusPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                8f,
                itemView.resources.displayMetrics
            )
            thumbnailImage.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, thumbRadiusPx)
                }
            }
            thumbnailImage.clipToOutline = true
        }

        fun bind(
            pose: MainActivity.PosePreset,
            isSelected: Boolean,
            isFavorite: Boolean,
            onPoseSelected: (MainActivity.PosePreset) -> Unit,
            onFavoriteToggled: (MainActivity.PosePreset) -> Unit
        ) {
            thumbnailImage.setImageBitmap(pose.thumbnail)
            nameText.text = pose.name
            categoryText.text = pose.category
            categoryText.setTextColor(if (isSelected) COLOR_CATEGORY_SELECTED else COLOR_CATEGORY_DEFAULT)
            card.contentDescription = "Apply ${pose.name} (${pose.category}) pose"

            favoriteButton.setImageResource(
                if (isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline
            )
            val starTint = when {
                isFavorite -> COLOR_FAVORITE_ACTIVE
                isSelected -> COLOR_CATEGORY_SELECTED
                else -> COLOR_FAVORITE_IDLE
            }
            favoriteButton.imageTintList = ColorStateList.valueOf(starTint)
            favoriteButton.contentDescription = itemView.context.getString(
                if (isFavorite) R.string.favorite_remove_desc else R.string.favorite_add_desc,
                pose.name
            )
            favoriteButton.setOnClickListener { onFavoriteToggled(pose) }

            val radiusPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                10f,
                itemView.resources.displayMetrics
            )
            val strokePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                1f,
                itemView.resources.displayMetrics
            ).toInt()

            val shape = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(if (isSelected) COLOR_ACCENT else COLOR_CHIP)
                setStroke(strokePx, if (isSelected) COLOR_ACCENT_BORDER else COLOR_CHIP_BORDER)
            }
            card.background = RippleDrawable(
                ColorStateList.valueOf(COLOR_RIPPLE),
                shape,
                null
            )
            card.setOnClickListener { onPoseSelected(pose) }
        }
    }

    companion object {
        private val COLOR_CHIP = Color.parseColor("#262D38")
        private val COLOR_CHIP_BORDER = Color.parseColor("#353F4E")
        private val COLOR_ACCENT = Color.parseColor("#2B6CB0")
        private val COLOR_ACCENT_BORDER = Color.parseColor("#5CA0E6")
        private val COLOR_RIPPLE = Color.parseColor("#40FFFFFF")
        private val COLOR_CATEGORY_DEFAULT = Color.parseColor("#9FB4CC")
        private val COLOR_CATEGORY_SELECTED = Color.parseColor("#DCEBFF")
        private val COLOR_FAVORITE_ACTIVE = Color.parseColor("#FBBF24")
        private val COLOR_FAVORITE_IDLE = Color.parseColor("#8FA0B5")
    }
}
