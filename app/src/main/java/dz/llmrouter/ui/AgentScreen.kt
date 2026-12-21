@Composable
private fun RowScope.TabItem(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.weight(1f).clickable { onClick() }.padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (selected) ClaudeAccent else ClaudeMuted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp, color = if (selected) ClaudeAccent else ClaudeMuted)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(0.6f).height(2.dp).background(if (selected) ClaudeAccent else Color.Transparent))
    }
}
