package rw.itunda.core.network

/** Neighbourhood-chat subject shown under the header: [label] ("Selling"), [title], [price] and a Color-set [art] name; [temperature] is the other party's manner temperature. */
data class ChatContextDto(val label: String? = null, val title: String, val price: String? = null, val art: String? = null, val temperature: Double? = null)
