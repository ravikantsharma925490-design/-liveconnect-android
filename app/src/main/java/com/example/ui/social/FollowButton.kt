package com.example.ui.social

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.FollowRelationState

/**
 * Reusable Follow / Follow back / Requested / Following / Mutual / Add button.
 * Always keeps at least 48dp accessible touch height.
 */
@Composable
fun FollowButton(
    relation: FollowRelationState,
    onFollow: () -> Unit,
    onUnfollow: () -> Unit,
    onCancelRequest: () -> Unit,
    preferAddLabel: Boolean = false,
    isBusy: Boolean = false,
    modifier: Modifier = Modifier
) {
    val label = when (relation) {
        FollowRelationState.None -> if (preferAddLabel) "Add" else "Follow"
        FollowRelationState.FollowBack -> "Follow back"
        FollowRelationState.Requested -> "Requested"
        FollowRelationState.Following -> "Following"
        FollowRelationState.Mutual -> "Friends"
        FollowRelationState.BlockedByMe -> "Blocked"
        FollowRelationState.BlockedByOther -> "Unavailable"
    }

    val isPrimary = relation == FollowRelationState.None || relation == FollowRelationState.FollowBack
    val clickAction = when (relation) {
        FollowRelationState.None, FollowRelationState.FollowBack -> onFollow
        FollowRelationState.Requested -> onCancelRequest
        FollowRelationState.Following, FollowRelationState.Mutual -> onUnfollow
        else -> ({})
    }

    if (isPrimary) {
        Button(
            onClick = clickAction,
            enabled = !isBusy && !relation.isBlocked,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = modifier.height(48.dp).testTag("follow_action_button")
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    } else {
        OutlinedButton(
            onClick = clickAction,
            enabled = !isBusy && !relation.isBlocked,
            shape = RoundedCornerShape(12.dp),
            colors = if (relation == FollowRelationState.Mutual) {
                ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
            } else {
                ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = modifier.height(48.dp).testTag("follow_action_button")
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
