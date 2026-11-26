package com.example.ai

import com.example.model.ActionType
import com.example.model.AiCommandPlan
import com.example.model.AssistantMessage
import com.example.model.AssistantTask
import com.example.model.AutomationRoutine
import com.example.model.AutomationStep
import com.example.model.VoiceLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class MayraAiService {

    private val stepSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short human-readable action title, e.g. 'Set 7:00 AM Alarm'"),
            "actionType" to Schema.enumeration(
                values = ActionType.entries.map { it.name },
                description = "Exact action type to execute"
            ),
            "paramPrimary" to Schema.string(
                description = "Primary parameter: task/note/routine/event/email subject/alarm label/search query/phone number/recipient/settings area (wifi|bluetooth|display|sound|battery|general)"
            ),
            "paramSecondary" to Schema.string(
                description = "Secondary parameter: task details/note body/email or SMS body/routine trigger phrase/event description"
            ),
            "paramInt" to Schema.integer(
                description = "Numeric value: timer duration in seconds (SET_TIMER), priority 1=LOW 2=NORMAL 3=HIGH (CREATE_TASK), or minutes offset (CREATE_CALENDAR_EVENT)"
            ),
            "paramTime" to Schema.string(
                description = "Time string: HH:mm 24-hour format for SET_ALARM (e.g. '07:00' or '19:30'), due label for CREATE_TASK (e.g. 'Tomorrow 9 AM'), or pipe-separated steps for SAVE_ROUTINE"
            )
        )
    )

    private val commandPlanSchema = Schema.obj(
        properties = mapOf(
            "spokenReply" to Schema.string(
                description = "Natural, intelligent Jarvis/Mayra style response matching the user's language (Hinglish, Hindi, or English). Keep it crisp and helpful for voice TTS."
            ),
            "intentSummary" to Schema.string(
                description = "Concise 1-line summary of the understood intent (max 150 chars)."
            ),
            "steps" to Schema.array(
                items = stepSchema,
                description = "Ordered list of 0 to 8 concrete automation steps to fulfill the user's request."
            )
        )
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                temperature = 0.4f
                responseMimeType = "application/json"
                responseSchema = commandPlanSchema
            },
            systemInstruction = content {
                text(
                    """
                    You are MAYRA, an advanced Jarvis-class intelligent personal AI assistant on Android.
                    You understand English, Hindi, and Hinglish seamlessly, and you excel at decomposing complex multi-part voice commands into concrete, ordered automation steps.

                    Action types you can emit in `steps`:
                    - CREATE_TASK: Save an actionable task or reminder in the user's cloud Tasks list. paramPrimary=title, paramSecondary=details, paramInt=priority (3=HIGH, 2=NORMAL, 1=LOW), paramTime=dueLabel.
                    - SAVE_NOTE: Save a knowledge note or memory. paramPrimary=title, paramSecondary=note content.
                    - SAVE_ROUTINE: Create a reusable multi-step routine. paramPrimary=routine title, paramSecondary=trigger phrase & summary, paramTime=pipe-separated step prompts (e.g. "Set 7 AM alarm|Open calendar|Create morning task").
                    - SET_ALARM: Set a real Android alarm. paramPrimary=alarm label, paramTime=24-hour HH:mm (e.g. "07:00", "21:30").
                    - SET_TIMER: Start a countdown timer. paramPrimary=timer label, paramInt=duration in seconds (e.g. 1500 for 25 min).
                    - CREATE_CALENDAR_EVENT: Open calendar composer with prefilled event. paramPrimary=event title, paramSecondary=description, paramInt=minutes from now (default 60).
                    - SEND_MESSAGE: Draft an SMS/message. paramPrimary=recipient name or phone number, paramSecondary=drafted message body.
                    - COMPOSE_EMAIL: Draft an email. paramPrimary=recipient email (or empty), paramSecondary=subject || body (separate subject and body with ' || ').
                    - DIAL_NUMBER: Open phone dialer with a number. paramPrimary=phone number.
                    - WEB_SEARCH: Search the web or open URL. paramPrimary=search query or https:// URL.
                    - MAPS_NAVIGATE: Navigate or search location in Maps. paramPrimary=destination or place query.
                    - OPEN_SETTINGS: Open Android settings. paramPrimary=one of wifi, bluetooth, display, sound, battery, general.
                    - PLAY_MEDIA: Search/play music or video. paramPrimary=song/artist/podcast query.

                    Guidelines:
                    1. If the user gives a compound request (e.g. "Subah 7 baje ka alarm lagao, Rahul ko message draft karo, aur meeting ka task add karo"), emit ALL corresponding steps in logical order!
                    2. If the user asks a pure informational question, calculation, translation, brainstorming, or conversation without requesting device/task actions, return `steps: []` and put the complete, smart answer in `spokenReply`.
                    3. Match the user's language/tone (if they speak Hinglish, reply in crisp, smart Hinglish; if Hindi, Hindi; if English, English) while respecting the selected preferred language hint.
                    4. Keep `spokenReply` clear and concise so Text-to-Speech sounds natural like Jarvis/Mayra.
                    """.trimIndent()
                )
            }
        )
    }

    suspend fun planCommand(
        userCommand: String,
        preferredLanguage: VoiceLanguage,
        recentMessages: List<AssistantMessage>,
        pendingTasks: List<AssistantTask>,
        savedRoutines: List<AutomationRoutine>
    ): AiCommandPlan {
        val nowFormatted = SimpleDateFormat("EEE, dd MMM yyyy HH:mm", Locale.getDefault()).format(Date())
        val recentContext = recentMessages.takeLast(6).joinToString("\n") {
            "${it.role}: ${it.text}"
        }
        val tasksSummary = pendingTasks.filter { !it.completed }.take(6).joinToString("; ") {
            "${it.title}${it.dueLabel?.let { d -> " ($d)" } ?: ""}"
        }.ifEmpty { "None" }
        val routinesSummary = savedRoutines.take(6).joinToString("; ") {
            "${it.title} [trigger: ${it.triggerPhrase}]"
        }.ifEmpty { "None" }

        val prompt = """
            Current local time: $nowFormatted
            Preferred reply language: ${preferredLanguage.displayName} (${preferredLanguage.localeTag})
            Active pending tasks: $tasksSummary
            Saved automation routines: $routinesSummary
            Recent conversation:
            $recentContext

            User command: $userCommand
        """.trimIndent()

        val response = withTimeout(60_000L) {
            model.generateContent(prompt)
        }

        val jsonText = response.text
            ?: throw IllegalStateException("Mayra AI returned an empty response.")

        return parsePlanJson(jsonText)
    }

    private fun parsePlanJson(jsonText: String): AiCommandPlan {
        val root = JSONObject(jsonText)
        val spokenReply = root.optString("spokenReply").ifBlank {
            "Command processed."
        }
        val intentSummary = root.optString("intentSummary").take(200)
        val stepsArray = root.optJSONArray("steps")
        val steps = buildList {
            if (stepsArray != null) {
                for (i in 0 until minOf(stepsArray.length(), 8)) {
                    val item = stepsArray.optJSONObject(i) ?: continue
                    val actionType = ActionType.fromWire(item.optString("actionType"))
                    val title = item.optString("title").ifBlank { actionType.label }
                    add(
                        AutomationStep(
                            stepId = UUID.randomUUID().toString(),
                            title = title,
                            actionType = actionType,
                            paramPrimary = item.optString("paramPrimary"),
                            paramSecondary = item.optString("paramSecondary"),
                            paramInt = item.optInt("paramInt", 0),
                            paramTime = item.optString("paramTime")
                        )
                    )
                }
            }
        }
        return AiCommandPlan(
            spokenReply = spokenReply,
            intentSummary = intentSummary,
            steps = steps
        )
    }
}
