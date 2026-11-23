package com.example.shopeeafftracker.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.shopeeafftracker.data.model.ShopeeAccount
import com.example.shopeeafftracker.ui.theme.ShopeeOrange
import com.example.shopeeafftracker.ui.theme.TextPrimaryDark
import com.example.shopeeafftracker.ui.theme.TextSecondaryGray
import com.example.shopeeafftracker.ui.viewmodel.AccountMonthlyStats
import java.text.DecimalFormat
import java.util.Locale

@Composable
fun AccountHistoryDialog(
    account: ShopeeAccount,
    selectedMonthIndex: Int,
    monthLabels: List<String>,
    stats: AccountMonthlyStats?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSelectMonth: (Int) -> Unit,
    onEditAccount: () -> Unit
) {
    val formatter = DecimalFormat("#,###")

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header (Account Name & Flag)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${account.name} ${account.region.flagEmoji}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = TextPrimaryDark
                        )
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng",
                            tint = TextSecondaryGray
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Month Tabs (Tháng Này | Tháng Trước | Tháng 9...)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFFE8E8EC))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    monthLabels.forEachIndexed { index, label ->
                        val isSelected = selectedMonthIndex == index
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (isSelected) ShopeeOrange else Color.Transparent)
                                .clickable { onSelectMonth(index) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (isSelected) Color.White else TextSecondaryGray
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Content Section (Loading vs Monthly Stats)
                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = ShopeeOrange, strokeWidth = 3.dp)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Đang tải doanh thu ${monthLabels.getOrNull(selectedMonthIndex) ?: "tháng"}...",
                                fontSize = 13.sp,
                                color = TextSecondaryGray
                            )
                        }
                    }
                } else if (stats != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF6EE))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp)
                        ) {
                            Text(
                                text = "DOANH THU HOA HỒNG (${stats.monthLabel})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = ShopeeOrange
                            )
                            Text(
                                text = "Kỳ: ${stats.dateRangeStr}",
                                fontSize = 12.sp,
                                color = TextSecondaryGray
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            val formattedComm = formatter.format(stats.totalCommission).replace(',', '.')
                            Text(
                                text = "💰 $formattedComm ${stats.currencySymbol}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 26.sp,
                                color = TextPrimaryDark
                            )

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = ShopeeOrange.copy(alpha = 0.2f), thickness = 1.dp)
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Lượt click", fontSize = 12.sp, color = TextSecondaryGray)
                                    Text(
                                        text = formatter.format(stats.totalClicks.toLong()),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = TextPrimaryDark
                                    )
                                }

                                Column {
                                    Text("Đơn chuyển đổi", fontSize = 12.sp, color = TextSecondaryGray)
                                    Text(
                                        text = "${formatter.format(stats.totalOrders.toLong())} đơn",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = TextPrimaryDark
                                    )
                                }

                                Column {
                                    val crRate = if (stats.totalClicks > 0) {
                                        String.format(Locale.getDefault(), "%.2f%%", (stats.totalOrders.toDouble() / stats.totalClicks) * 100)
                                    } else "0.00%"
                                    Text("Tỷ lệ CR", fontSize = 12.sp, color = TextSecondaryGray)
                                    Text(
                                        text = crRate,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = ShopeeOrange
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Action Buttons (Chỉnh Sửa Cookie & Đóng)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onEditAccount()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = ShopeeOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Sửa Cookie",
                            color = ShopeeOrange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }

                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Đóng",
                            color = TextSecondaryGray,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}
