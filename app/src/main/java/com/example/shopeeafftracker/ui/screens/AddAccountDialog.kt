package com.example.shopeeafftracker.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shopeeafftracker.data.model.AccountCommissionDetail
import com.example.shopeeafftracker.data.model.AccountGroups
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.data.model.ShopeeRegion
import com.example.shopeeafftracker.ui.theme.ShopeeOrange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAccountDialog(
    existingAccount: ShopeeAccount? = null,
    currentReportDate: String = "21-09-2026",
    existingDetail: AccountCommissionDetail? = null,
    defaultRegion: ShopeeRegion = ShopeeRegion.VN,
    availableGroups: List<String> = listOf(AccountGroups.DEFAULT_GROUP),
    defaultGroup: String = AccountGroups.DEFAULT_GROUP,
    onDismiss: () -> Unit,
    onOpenShopeeLogin: (ShopeeRegion) -> Unit,
    onImportTxtFile: () -> Unit,
    onSaveAccount: (ShopeeAccount, Long?, Int?, Int?) -> Unit
) {
    var accountName by remember { mutableStateOf(existingAccount?.name ?: "") }
    var cookieOrToken by remember { mutableStateOf(existingAccount?.cookieOrToken ?: "") }
    var loginUsername by remember { mutableStateOf(existingAccount?.loginUsername ?: "") }
    var loginPassword by remember { mutableStateOf(existingAccount?.loginPassword ?: "") }
    var passwordVisible by remember { mutableStateOf(false) }
    var selectedRegion by remember { mutableStateOf(existingAccount?.region ?: defaultRegion) }
    var regionDropdownExpanded by remember { mutableStateOf(false) }
    val groupChoices = remember(availableGroups, existingAccount, defaultGroup) {
        (availableGroups + listOfNotNull(existingAccount?.groupName, defaultGroup))
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != AccountGroups.ALL_FILTER }
            .distinct()
            .ifEmpty { listOf(AccountGroups.DEFAULT_GROUP) }
    }
    var selectedGroup by remember {
        mutableStateOf(
            existingAccount?.groupName?.trim()?.ifEmpty { AccountGroups.DEFAULT_GROUP }
                ?: defaultGroup.trim().ifEmpty { AccountGroups.DEFAULT_GROUP }
        )
    }
    var groupDropdownExpanded by remember { mutableStateOf(false) }

    var manualCommissionStr by remember {
        mutableStateOf(existingDetail?.totalCommission?.toString() ?: "")
    }
    var manualClicksStr by remember {
        mutableStateOf(existingDetail?.clickCount?.toString() ?: "")
    }
    var manualOrdersStr by remember {
        mutableStateOf(existingDetail?.orderCount?.toString() ?: "")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingAccount == null) "Thêm Tài Khoản Shopee" else "Cập Nhật Tài Khoản",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Thị trường / Quốc gia:",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(4.dp))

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

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Nhóm tài khoản:",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(4.dp))

                ExposedDropdownMenuBox(
                    expanded = groupDropdownExpanded,
                    onExpandedChange = { groupDropdownExpanded = !groupDropdownExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedGroup,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = groupDropdownExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
                    )
                    ExposedDropdownMenu(
                        expanded = groupDropdownExpanded,
                        onDismissRequest = { groupDropdownExpanded = false }
                    ) {
                        groupChoices.forEach { grpOption ->
                            DropdownMenuItem(
                                text = { Text(grpOption) },
                                onClick = {
                                    selectedGroup = grpOption
                                    groupDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (existingAccount == null) {
                    Button(
                        onClick = { onOpenShopeeLogin(selectedRegion) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ShopeeOrange)
                    ) {
                        Text(
                            text = "🔑 Đăng Nhập Shopee ${selectedRegion.flagEmoji} (WebView)",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = onImportTxtFile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "📄 Nhập File .TXT (name|cookie|PH|user|pass)",
                            fontWeight = FontWeight.Bold,
                            color = ShopeeOrange,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                }

                OutlinedTextField(
                    value = accountName,
                    onValueChange = { accountName = it },
                    label = { Text("Tên tài khoản (VD: PH3001)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = cookieOrToken,
                    onValueChange = { cookieOrToken = it },
                    label = { Text("Cookie Shopee (SPC_EC=...)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = loginUsername,
                    onValueChange = { loginUsername = it },
                    label = { Text("User đăng nhập (dự phòng Get Cookie)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = loginPassword,
                    onValueChange = { loginPassword = it },
                    label = { Text("Mật khẩu (dự phòng Get Cookie)") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                contentDescription = "Hiện/Ẩn mật khẩu"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Chỉ Số Nhập Thủ Công Kỳ $currentReportDate:",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = manualCommissionStr,
                        onValueChange = { manualCommissionStr = it },
                        label = { Text("Hoa hồng") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedTextField(
                        value = manualClicksStr,
                        onValueChange = { manualClicksStr = it },
                        label = { Text("Clicks") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedTextField(
                        value = manualOrdersStr,
                        onValueChange = { manualOrdersStr = it },
                        label = { Text("Đơn") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (accountName.isNotBlank()) {
                        val commissionVal = manualCommissionStr.trim().toLongOrNull()
                        val clicksVal = manualClicksStr.trim().toIntOrNull()
                        val ordersVal = manualOrdersStr.trim().toIntOrNull()

                        val accountToSave = (existingAccount ?: ShopeeAccount(name = accountName, cookieOrToken = cookieOrToken)).copy(
                            name = accountName.trim(),
                            cookieOrToken = cookieOrToken.trim(),
                            region = selectedRegion,
                            groupName = selectedGroup.trim().ifEmpty { AccountGroups.DEFAULT_GROUP },
                            loginUsername = loginUsername.trim(),
                            loginPassword = loginPassword
                        )
                        onSaveAccount(accountToSave, commissionVal, clicksVal, ordersVal)
                    }
                }
            ) {
                Text("Lưu", fontWeight = FontWeight.Bold, color = ShopeeOrange)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}
