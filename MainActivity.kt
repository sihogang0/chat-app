package com.alphacircle.chatappp

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MyApp()
        }
    }
}

data class ChatMessage(
    val senderName: String,
    val text: String,
    val isUser: Boolean,
    val timestamp: String
)

@Composable
fun MyApp() {
    MaterialTheme {
        AppContent()
    }
}

@Composable
fun AppContent() {
    var currentScreen by remember { mutableStateOf("nameInput") }
    var userName by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize()) {
        when (currentScreen) {
            "nameInput" -> NameInputScreen(onNameEntered = {
                userName = it
                currentScreen = "chat"
            })
            "chat" -> ChatScreen(userName)
        }
    }
}

@Composable
fun NameInputScreen(onNameEntered: (String) -> Unit) {
    var name by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextField(
            value = name,
            onValueChange = { name = it }, // 필터 제거, 모든 문자 입력 가능
            label = { Text("이름을 입력하세요") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { if (name.isNotBlank()) onNameEntered(name) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("입장")
        }
    }
}

interface OpenAIApi {
    @Headers("Content-Type: application/json")
    @POST("v1/chat/completions")
    suspend fun createChatCompletion(@Body request: ChatRequest): ChatResponse
}

data class ChatRequest(
    val model: String = "gpt-3.5-turbo",
    val messages: List<Message>
)

data class Message(
    val role: String,
    val content: String
)

data class ChatResponse(
    val choices: List<Choice>
)

data class Choice(
    val message: Message
)

@Composable
fun ChatScreen(userName: String) {
    var message by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val apiKey = "" // 여기에 실제 API 키 입력

    val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request().newBuilder()
            .addHeader("Authorization", apiKey)
            .build()
        chain.proceed(request)
    }.build()

    val retrofit = Retrofit.Builder()
        .baseUrl("https://api.openai.com/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val openAIApi = retrofit.create(OpenAIApi::class.java)

    fun currentTime(): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        return sdf.format(Date())
    }

    fun sendMessage(text: String, senderName: String, isUser: Boolean) {
        messages.add(0, ChatMessage(senderName, text, isUser, currentTime()))
    }

    var lastRequestTime by remember { mutableStateOf(0L) }
    val minInterval = 1500L

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            coroutineScope.launch {
                listState.animateScrollToItem(0)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).padding(8.dp),
            reverseLayout = true,
            state = listState
        ) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Column(
                        modifier = Modifier
                            .background(
                                color = if (msg.isUser) Color(0xFFDCF8C6) else Color.LightGray,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(6.dp)
                            .widthIn(min = 40.dp, max = 180.dp)
                    ) {
                        Text(
                            text = msg.senderName,
                            fontSize = 12.sp,
                            color = Color.DarkGray,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                        Text(text = msg.text, fontSize = 16.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = msg.timestamp,
                            fontSize = 12.sp,
                            color = Color.DarkGray,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextField(
                value = message,
                onValueChange = { message = it }, // 필터 제거, 모든 문자 입력 가능
                placeholder = { Text("메시지를 입력하세요") },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                singleLine = false
            )
            Button(onClick = {
                val currentTimeMillis = System.currentTimeMillis()
                if (message.isNotBlank()) {
                    if (currentTimeMillis - lastRequestTime < minInterval) {
                        sendMessage("너무 빠릅니다. 잠시 기다려 주세요.", "ChatGPT", false)
                        return@Button
                    }

                    lastRequestTime = currentTimeMillis

                    val userMessage = message
                    sendMessage(userMessage, userName, true)
                    message = ""
                    coroutineScope.launch {
                        try {
                            var retryCount = 0
                            val maxRetries = 1
                            val delayMillis = 5000L
                            var reply: String? = null

                            while (retryCount < maxRetries) {
                                try {
                                    val response = openAIApi.createChatCompletion(
                                        ChatRequest(
                                            messages = listOf(
                                                Message("user", userMessage)
                                            )
                                        )
                                    )
                                    reply = response.choices.firstOrNull()?.message?.content
                                    break
                                } catch (e: Exception) {
                                    e.message?.let { Log.e("chatGPT", it) }
                                    retryCount++
                                    if (retryCount >= maxRetries) throw e
                                    delay(delayMillis)
                                }
                            }

                            sendMessage(reply?.trim() ?: "응답을 받을 수 없습니다.", "ChatGPT", false)
                        } catch (e: Exception) {
                            sendMessage("에러 발생: ${e.localizedMessage}", "ChatGPT", false)
                        }
                    }
                }
            }) {
                Text("전송")
            }
        }
    }
}
