package com.scann.thekami.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.scann.thekami.model.QrContentEncoder
import com.scann.thekami.model.QrContentType

private val wifiSecurityOptions = listOf("WPA/WPA2", "WEP", "None")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QrInputForm(
    type: QrContentType,
    busy: Boolean,
    error: String?,
    onInputChanged: () -> Unit,
    onGenerate: (String) -> Unit
) {
    var text by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var ssid by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var security by rememberSaveable { mutableStateOf(wifiSecurityOptions.first()) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var contactName by rememberSaveable { mutableStateOf("") }
    var contactPhone by rememberSaveable { mutableStateOf("") }
    var contactEmail by rememberSaveable { mutableStateOf("") }
    var contactOrg by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var emailBody by rememberSaveable { mutableStateOf("") }
    var smsNumber by rememberSaveable { mutableStateOf("") }
    var smsBody by rememberSaveable { mutableStateOf("") }

    val content = with(QrContentEncoder) {
        when (type) {
            QrContentType.TEXT -> encodeText(text)
            QrContentType.URL -> if (url.isNotBlank()) encodeUrl(url) else ""
            QrContentType.WIFI -> if (ssid.isNotBlank()) encodeWifi(ssid, password, security, hidden) else ""
            QrContentType.CONTACT -> if (contactName.isNotBlank() || contactPhone.isNotBlank()) {
                encodeContact(contactName, contactPhone, contactEmail, contactOrg)
            } else ""
            QrContentType.PHONE -> if (phone.isNotBlank()) encodePhone(phone) else ""
            QrContentType.EMAIL -> if (email.isNotBlank()) encodeEmail(email, subject, emailBody) else ""
            QrContentType.SMS -> if (smsNumber.isNotBlank()) encodeSms(smsNumber, smsBody) else ""
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        with(QrFieldControls(busy, showPassword, { showPassword = !showPassword }, onInputChanged)) {
            when (type) {
                QrContentType.TEXT -> Field(text, "Text", capitalization = KeyboardCapitalization.Sentences,
                    ime = ImeAction.Default, lines = 5) { text = it }
                QrContentType.URL -> Field(url, "Link (e.g. example.com)", KeyboardType.Uri, ime = ImeAction.Done) { url = it }
                QrContentType.WIFI -> {
                    Field(ssid, "Network name (SSID)") { ssid = it }
                    Text("Network security", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        wifiSecurityOptions.forEach { option ->
                            FilterChip(security == option, onClick = { security = option; onInputChanged() },
                                label = { Text(option) }, enabled = !busy)
                        }
                    }
                    if (security != "None") {
                        Field(password, "Password", KeyboardType.Password, ime = ImeAction.Done) { password = it }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(hidden, enabled = !busy, role = Role.Checkbox,
                            onValueChange = { hidden = it; onInputChanged() }),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(hidden, onCheckedChange = null, enabled = !busy)
                        Spacer(Modifier.width(12.dp))
                        Text("Hidden network")
                    }
                }
                QrContentType.CONTACT -> {
                    Field(contactName, "Full name", capitalization = KeyboardCapitalization.Words) { contactName = it }
                    Field(contactPhone, "Phone number", KeyboardType.Phone) { contactPhone = it }
                    Field(contactEmail, "Email (optional)", KeyboardType.Email) { contactEmail = it }
                    Field(contactOrg, "Organization (optional)", capitalization = KeyboardCapitalization.Words,
                        ime = ImeAction.Done) { contactOrg = it }
                }
                QrContentType.PHONE -> Field(phone, "Phone number", KeyboardType.Phone, ime = ImeAction.Done) { phone = it }
                QrContentType.EMAIL -> {
                    Field(email, "Email address", KeyboardType.Email) { email = it }
                    Field(subject, "Subject (optional)", capitalization = KeyboardCapitalization.Sentences) { subject = it }
                    Field(emailBody, "Message (optional)", capitalization = KeyboardCapitalization.Sentences,
                        ime = ImeAction.Default, lines = 4) { emailBody = it }
                }
                QrContentType.SMS -> {
                    Field(smsNumber, "Phone number", KeyboardType.Phone) { smsNumber = it }
                    Field(smsBody, "Message (optional)", capitalization = KeyboardCapitalization.Sentences,
                        ime = ImeAction.Default, lines = 4) { smsBody = it }
                }
            }
        }
        GenerateButton(busy, content.isNotBlank(), error) { onGenerate(content) }
    }
}

private class QrFieldControls(
    val busy: Boolean,
    val showPassword: Boolean,
    val togglePassword: () -> Unit,
    val onInputChanged: () -> Unit
)

@Composable
private fun QrFieldControls.Field(
    value: String, label: String, keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    ime: ImeAction = ImeAction.Next, lines: Int = 1,
    onChanged: (String) -> Unit
) {
    val visibilityAction: (@Composable () -> Unit)? = if (keyboard == KeyboardType.Password) {
        { TextButton(onClick = togglePassword) { Text(if (showPassword) "Hide" else "Show") } }
    } else null
    OutlinedTextField(
        value = value, onValueChange = { onChanged(it); onInputChanged() },
        modifier = Modifier.fillMaxWidth(), enabled = !busy, label = { Text(label) },
        singleLine = lines == 1, minLines = if (lines > 1) 2 else 1, maxLines = lines,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboard, imeAction = ime),
        visualTransformation = if (keyboard == KeyboardType.Password && !showPassword) {
            PasswordVisualTransformation()
        } else VisualTransformation.None,
        trailingIcon = visibilityAction
    )
}
