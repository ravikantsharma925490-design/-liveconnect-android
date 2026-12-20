package com.example.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MUTUAL_FOLLOW_LOCK_MESSAGE
import com.example.data.model.SocialUserCard
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserSearchChatModal(
    candidates: List<SocialUserCard>,
    isLoading: Boolean,
    canChat: (SocialUserCard) -> Boolean,
    onSearch: (String) -> Unit,
    onStartDirect: (String) -> Unit,
    onCreateGroup: (name: String, memberIds: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Direct, 1 = Create Group
    var query by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("") }
    var selectedGroupIds by remember { mutableStateOf(setOf<String>()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (modeTab == 0) "New chat" else "Create group",
                style = MaterialTheme.typography.titleLarge
            )

            PrimaryTabRow(selectedTabIndex = modeTab) {
                Tab(selected = modeTab == 0, onClick = { modeTab = 0 }, text = { Text("Direct chat") })
                Tab(selected = modeTab == 1, onClick = { modeTab = 1 }, text = { Text("New group") })
            }

            if (modeTab == 1) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it.take(80) },
                    label = { Text("Group name") },
                    leadingIcon = { Icon(Icons.Outlined.Group, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("create_group_name_input")
                )
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it; onSearch(it) },
                placeholder = { Text("Search by name or @username") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("new_chat_search_input")
            )

            if (isLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val displayed = if (modeTab == 1) candidates.filter { canChat(it) } else candidates
                    if (displayed.isEmpty()) {
                        item {
                            Text(
                                text = if (modeTab == 1) "Only mutual followers can be added to a group."
                                else "No users found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(displayed, key = { it.id }) { user ->
                            val unlocked = canChat(user)
                            val checked = user.id in selectedGroupIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = unlocked) {
                                        if (modeTab == 0) {
                                            onStartDirect(user.id)
                                        } else {
                                            selectedGroupIds = if (checked) selectedGroupIds - user.id
                                            else selectedGroupIds + user.id
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(displayName = user.displayName, isOnline = user.isOnline, size = 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = user.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (user.isVerified) {
                                            Spacer(Modifier.width(4.dp))
                                            VerifiedBadge(size = 14.dp)
                                        }
                                    }
                                    Text(
                                        text = if (unlocked) "@${user.username}" else MUTUAL_FOLLOW_LOCK_MESSAGE,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (modeTab == 1) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { next ->
                                            selectedGroupIds = if (next) selectedGroupIds + user.id
                                            else selectedGroupIds - user.id
                                        }
                                    )
                                } else if (!unlocked) {
                                    Icon(
                                        Icons.Outlined.Lock,
                                        contentDescription = "Locked",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (modeTab == 1) {
                Button(
                    onClick = { onCreateGroup(groupName, selectedGroupIds.toList()) },
                    enabled = groupName.trim().length >= 2 && selectedGroupIds.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("confirm_create_group_button")
                ) {
                    Text("Create group (${selectedGroupIds.size})")
                }
            }
        }
    }
}
