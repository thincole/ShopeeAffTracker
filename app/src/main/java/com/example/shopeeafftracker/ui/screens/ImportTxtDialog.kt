package com.example.shopeeafftracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shopeeafftracker.data.model.AccountGroups
import com.example.shopeeafftracker.data.model.GoogleSheetSyncConfig
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.ui.theme.ShopeeOrange
import com.example.shopeeafftracker.ui.theme.ShopeeRed
import com.example.shopeeafftracker.ui.theme.TextPrimaryDark
import com.example.shopeeafftracker.ui.theme.TextSecondaryGray

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportTxtDialog(
    initialRegion: ShopeeRegion = ShopeeRegion.VN,
    availableGroups: List<String> = listOf(AccountGroups.DEFAULT_GROUP),
    initialGroupFilter: String = AccountGroups.ALL_FILTER,
    initialSheetConfig: GoogleSheetSyncConfig = GoogleSheetSyncConfig(),
    loadSheetConfigForGroup: (String) -> GoogleSheetSyncConfig = { initialSheetConfig },
    isSyncingSheet: Boolean = false,
    sheetSyncStatus: String = "",
    onDismiss: () -> Unit,
    onConfirmSelectFile: (ShopeeRegion, String) -> Unit,
    onSyncGoogleSheet: (GoogleSheetSyncConfig, ShopeeRegion, String) -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Google Sheet, 1 = File .TXT
    var selectedRegion by remember { mutableStateOf(initialRegion) }
    var regionDropdownExpanded by remember { mutableStateOf(false) }

    val concreteGroups = remember(availableGroups) {
        availableGroups
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != AccountGroups.ALL_FILTER }
            .distinct()
            .ifEmpty { listOf(AccountGroups.DEFAULT_GROUP) }
    }
    var selectedTxtGroup by remember {
        mutableStateOf(
            if (initialGroupFilter == AccountGroups.ALL_FILTER) concreteGroups.first()
            else initialGroupFilter
        )
    }
    var txtGroupExpanded by remember { mutableStateOf(false) }

    var selectedSheetGroup by remember { mutableStateOf(initialGroupFilter) }
    var sheetGroupExpanded by remember { mutableStateOf(false) }

    var sheetUrl by remember { mutableStateOf(initialSheetConfig.sheetUrl) }
    var defaultPass by remember { mutableStateOf(initialSheetConfig.defaultPassword) }
    var onlyExisting by remember { mutableStateOf(initialSheetConfig.onlyExisting) }
    var codeCol by remember { mutableStateOf(initialSheetConfig.codeCol) }
    var vnCol by remember { mutableStateOf(initialSheetConfig.vnCol) }
    var phCol by remember { mutableStateOf(initialSheetConfig.phCol) }
    var idCol by remember { mutableStateOf(initialSheetConfig.idCol) }
    var myCol by remember { mutableStateOf(initialSheetConfig.myCol) }
    var thCol by remember { mutableStateOf(initialSheetConfig.thCol) }

    fun applyLoadedConfig(cfg: GoogleSheetSyncConfig) {
        sheetUrl = cfg.sheetUrl
        defaultPass = cfg.defaultPassword
        onlyExisting = cfg.onlyExisting
        codeCol = cfg.codeCol
        vnCol = cfg.vnCol
        phCol = cfg.phCol
        idCol = cfg.idCol
        myCol = cfg.myCol
        thCol = cfg.thCol
    }

    AlertDialog(
        onDismissRequest = { if (!isSyncingSheet) onDismiss() },
        title = {
            Text(
                text = "📥 Nhập TK / Google Sheet",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF3F4F6))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Google Sheet (U/P)" to 0, "File .TXT" to 1).forEach { (label, idx) ->
                        val selected = activeTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) ShopeeOrange else Color.Transparent)
                                .clickable(enabled = !isSyncingSheet) { activeTab = idx }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.White else TextPrimaryDark
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (activeTab == 0) {
                    Text(
                        text = "Nhóm áp dụng:",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    ExposedDropdownMenuBox(
                        expanded = sheetGroupExpanded,
                        onExpandedChange = { if (!isSyncingSheet) sheetGroupExpanded = !sheetGroupExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = if (selectedSheetGroup == AccountGroups.ALL_FILTER) "Tất cả các nhóm" else selectedSheetGroup,
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSyncingSheet,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sheetGroupExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
                        )
                        ExposedDropdownMenu(
                            expanded = sheetGroupExpanded,
                            onDismissRequest = { sheetGroupExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Tất cả các nhóm") },
                                onClick = {
                                    selectedSheetGroup = AccountGroups.ALL_FILTER
                                    applyLoadedConfig(loadSheetConfigForGroup(AccountGroups.ALL_FILTER))
                                    sheetGroupExpanded = false
                                }
                            )
                            concreteGroups.forEach { grp ->
                                DropdownMenuItem(
                                    text = { Text(grp) },
                                    onClick = {
                                        selectedSheetGroup = grp
                                        applyLoadedConfig(loadSheetConfigForGroup(grp))
                                        sheetGroupExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = sheetUrl,
                        onValueChange = { sheetUrl = it },
                        label = { Text("Link Google Sheet") },
                        singleLine = false,
                        maxLines = 3,
                        enabled = !isSyncingSheet,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = defaultPass,
                        onValueChange = { defaultPass = it },
                        label = { Text("Pass mặc định (trống = đọc ô D2)") },
                        placeholder = { Text("Khoa01@c") },
                        singleLine = true,
                        enabled = !isSyncingSheet,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF9FAFB))
                            .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Cột User theo thị trường (trống = tự nhận)",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = TextPrimaryDark
                            )
                            Text(
                                text = "Nhập chữ cái cột trên Google Sheet (VD: F, I, L, P)",
                                fontSize = 11.sp,
                                color = TextSecondaryGray
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SheetColumnBox(
                                label = "🇻🇳 VN",
                                placeholder = "P",
                                value = vnCol,
                                enabled = !isSyncingSheet,
                                onValueChange = { vnCol = GoogleSheetSyncConfig.normalizeColumnInput(it) },
                                modifier = Modifier.weight(1f)
                            )
                            SheetColumnBox(
                                label = "🇵🇭 PH",
                                placeholder = "F",
                                value = phCol,
                                enabled = !isSyncingSheet,
                                onValueChange = { phCol = GoogleSheetSyncConfig.normalizeColumnInput(it) },
                                modifier = Modifier.weight(1f)
                            )
                            SheetColumnBox(
                                label = "🇮🇩 ID",
                                placeholder = "L",
                                value = idCol,
                                enabled = !isSyncingSheet,
                                onValueChange = { idCol = GoogleSheetSyncConfig.normalizeColumnInput(it) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SheetColumnBox(
                                label = "🇲🇾 MY",
                                placeholder = "I",
                                value = myCol,
                                enabled = !isSyncingSheet,
                                onValueChange = { myCol = GoogleSheetSyncConfig.normalizeColumnInput(it) },
                                modifier = Modifier.weight(1f)
                            )
                            SheetColumnBox(
                                label = "🇹🇭 TH",
                                placeholder = "TH",
                                value = thCol,
                                enabled = !isSyncingSheet,
                                onValueChange = { thCol = GoogleSheetSyncConfig.normalizeColumnInput(it) },
                                modifier = Modifier.weight(1f)
                            )
                            SheetColumnBox(
                                label = "🏷 Mã TK",
                                placeholder = "E",
                                value = codeCol,
                                enabled = !isSyncingSheet,
                                onValueChange = { codeCol = GoogleSheetSyncConfig.normalizeColumnInput(it) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Chỉ cập nhật TK đã có",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = TextPrimaryDark
                            )
                            Text(
                                text = "Giữ nguyên cookie, tự khớp VN/PH/ID/MY/TH",
                                fontSize = 11.sp,
                                color = TextSecondaryGray
                            )
                        }
                        Switch(
                            checked = onlyExisting,
                            onCheckedChange = { onlyExisting = it },
                            enabled = !isSyncingSheet,
                            colors = SwitchDefaults.colors(checkedTrackColor = ShopeeOrange)
                        )
                    }

                    if (!onlyExisting) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Thị trường thêm mới từ Sheet:",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        ExposedDropdownMenuBox(
                            expanded = regionDropdownExpanded,
                            onExpandedChange = { if (!isSyncingSheet) regionDropdownExpanded = !regionDropdownExpanded },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = selectedRegion.displayName,
                                onValueChange = {},
                                readOnly = true,
                                enabled = !isSyncingSheet,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = regionDropdownExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth(),
                                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
                            )
                            ExposedDropdownMenu(
                                expanded = regionDropdownExpanded,
                                onDismissRequest = { regionDropdownExpanded = false }
                            ) {
                                ShopeeRegion.entries.forEach { regionOption ->
                                    DropdownMenuItem(
                                        text = { Text(regionOption.displayName) },
                                        onClick = {
                                            selectedRegion = regionOption
                                            regionDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (sheetSyncStatus.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = sheetSyncStatus,
                            fontSize = 12.sp,
                            color = if (sheetSyncStatus.startsWith("Đã nạp")) Color(0xFF15803D) else ShopeeRed
                        )
                    }
                } else {
                    Text(
                        text = "Thị trường cho danh sách tài khoản trong file:",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    ExposedDropdownMenuBox(
                        expanded = regionDropdownExpanded,
                        onExpandedChange = { regionDropdownExpanded = !regionDropdownExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = selectedRegion.displayName,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = regionDropdownExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
                        )
                        ExposedDropdownMenu(
                            expanded = regionDropdownExpanded,
                            onDismissRequest = { regionDropdownExpanded = false }
                        ) {
                            ShopeeRegion.entries.forEach { regionOption ->
                                DropdownMenuItem(
                                    text = { Text(regionOption.displayName) },
                                    onClick = {
                                        selectedRegion = regionOption
                                        regionDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Nhóm tài khoản:",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    ExposedDropdownMenuBox(
                        expanded = txtGroupExpanded,
                        onExpandedChange = { txtGroupExpanded = !txtGroupExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = selectedTxtGroup,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = txtGroupExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
                        )
                        ExposedDropdownMenu(
                            expanded = txtGroupExpanded,
                            onDismissRequest = { txtGroupExpanded = false }
                        ) {
                            concreteGroups.forEach { grp ->
                                DropdownMenuItem(
                                    text = { Text(grp) },
                                    onClick = {
                                        selectedTxtGroup = grp
                                        txtGroupExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Định dạng mỗi dòng TXT:\n• name|cookie\n• name|cookie|PH\n• name|cookie|PH|user|pass\n• name|cookie|PH|user|pass|Nhóm",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
            }
        },
        confirmButton = {
            if (activeTab == 0) {
                Button(
                    onClick = {
                        onSyncGoogleSheet(
                            GoogleSheetSyncConfig(
                                sheetUrl = sheetUrl.trim(),
                                defaultPassword = defaultPass.trim(),
                                onlyExisting = onlyExisting,
                                codeCol = GoogleSheetSyncConfig.normalizeColumnInput(codeCol),
                                vnCol = GoogleSheetSyncConfig.normalizeColumnInput(vnCol),
                                phCol = GoogleSheetSyncConfig.normalizeColumnInput(phCol),
                                idCol = GoogleSheetSyncConfig.normalizeColumnInput(idCol),
                                myCol = GoogleSheetSyncConfig.normalizeColumnInput(myCol),
                                thCol = GoogleSheetSyncConfig.normalizeColumnInput(thCol)
                            ),
                            selectedRegion,
                            selectedSheetGroup
                        )
                    },
                    enabled = !isSyncingSheet && sheetUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                ) {
                    if (isSyncingSheet) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Đang nạp...", fontWeight = FontWeight.Bold, color = Color.White)
                    } else {
                        Text("Nạp User/Pass", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            } else {
                Button(
                    onClick = { onConfirmSelectFile(selectedRegion, selectedTxtGroup) },
                    colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                ) {
                    Text("📁 Chọn File .TXT", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSyncingSheet) {
                Text("Hủy")
            }
        }
    )
}

@Composable
private fun SheetColumnBox(
    label: String?,
    placeholder: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimaryDark,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (enabled) Color.White else Color(0xFFF3F4F6))
                .border(
                    width = 1.dp,
                    color = if (value.isNotEmpty()) ShopeeOrange else Color(0xFFD1D5DB),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    color = Color(0xFF9CA3AF),
                    textAlign = TextAlign.Center
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                cursorBrush = SolidColor(ShopeeOrange),
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimaryDark,
                    textAlign = TextAlign.Center
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
