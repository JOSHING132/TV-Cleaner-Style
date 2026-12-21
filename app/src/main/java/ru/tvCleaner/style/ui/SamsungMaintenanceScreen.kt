package ru.tvCleaner.style.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.tvCleaner.style.data.SamsungGuide
import ru.tvCleaner.style.data.SamsungMaintenanceCatalog
import ru.tvCleaner.style.ui.design.PrimaryButton
import ru.tvCleaner.style.ui.design.SecondaryButton
import ru.tvCleaner.style.ui.design.SectionCard

@Composable
internal fun SamsungMaintenanceScreen() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var catalog by remember { mutableStateOf<SamsungMaintenanceCatalog?>(null) }
    var input by rememberSaveable { mutableStateOf("") }
    var guide by remember { mutableStateOf<SamsungGuide?>(null) }
    var step by remember { mutableIntStateOf(0) }
    var updating by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    LaunchedEffect(context) {
        try {
            catalog = SamsungMaintenanceCatalog.load(context)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "Не удалось открыть каталог Samsung."
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val activeGuide = guide
        if (activeGuide != null) {
            SectionCard(title = activeGuide.title) {
                Text(activeGuide.warning)
                if (step == 0) {
                    PrimaryButton("Показать шаги", onClick = { step = 1 })
                } else {
                    Text("Шаг $step из ${activeGuide.steps.size}")
                    Text(activeGuide.steps[step - 1])
                    PrimaryButton(if (step == activeGuide.steps.size) "Закрыть инструкцию" else "Дальше", onClick = {
                        if (step == activeGuide.steps.size) guide = null else step++
                    })
                    SecondaryButton("Предыдущий шаг", onClick = { step-- })
                }
                SecondaryButton("К списку действий", onClick = { guide = null })
            }
            return@Column
        }

        SectionCard(title = "Код модели") {
            Text("Введите Model Code с наклейки на телевизоре. Например, UE40H6400AKXXU.")
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(32) },
                label = { Text("Model Code") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        val current = catalog
        if (current != null && input.isNotBlank()) {
            val model = current.recognize(input)
            if (model == null) {
                Text("Код серии H или HU не распознан. Проверьте полный Model Code.")
            } else {
                SectionCard(title = "Samsung ${model.code}") {
                    Text("Серия ${model.series} · Samsung Legacy")
                    if (model.guides.isEmpty()) {
                        Text("Для этой серии пока нет проверенных инструкций.")
                    } else {
                        Text("Выполняйте шаги пультом. Названия пунктов могут отличаться по региону и прошивке.")
                        model.guides.forEach { option ->
                            SecondaryButton(option.title, onClick = {
                                step = 0
                                guide = option
                            })
                        }
                    }
                }
            }
        }

        SectionCard(title = "Каталог Samsung") {
            current?.let { Text("Версия ${it.revision}") }
            if (status.isNotEmpty()) Text(status)
            SecondaryButton(if (updating) "Проверяю…" else "Проверить обновление", enabled = !updating, onClick = {
                updating = true
                status = ""
                scope.launch {
                    try {
                        val updated = SamsungMaintenanceCatalog.update(context)
                        catalog = updated
                        status = if (updated.revision == current?.revision) "Каталог уже актуален."
                        else "Каталог обновлён."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        status = "Обновление недоступно. Можно использовать сохранённый каталог."
                    } finally {
                        updating = false
                    }
                }
            })
        }
    }
}
