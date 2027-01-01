package com.example.core

/** Sentences about the three kinds of account. */
class SignUpStrings(
    val chooseTitle: String,
    val user: String,
    val userHint: String,
    val hospital: String,
    val hospitalHint: String,
    val driver: String,
    val driverHint: String,
    val formTitle: String,
    val userNote: String,
    val reviewNote: String,
    val fullName: String,
    val driverName: String,
    val vehiclePlate: String,
    val ambulanceType: String,
    val typeBasic: String,
    val typeAdvanced: String,
    val typeNewborn: String,
    val finish: String,
    val finishing: String,
    val finished: String,
    val yourHospital: String,
    val yourAmbulance: String,
    val availabilityQuestion: String,
    val availabilityNote: String,
    val free: String,
    val busy: String,
    val offDuty: String,
    val availabilitySaved: String,
    val accountKind: (String) -> String,
    val change: String,
) {
    /** The wording for a stored ambulance type such as "BASIC". */
    fun ambulanceTypeName(type: String): String = when (type) {
        "BASIC" -> typeBasic
        "ADVANCED" -> typeAdvanced
        "NEONATAL" -> typeNewborn
        else -> type
    }

    /** The wording for a stored availability such as "AVAILABLE". */
    fun availabilityName(availability: String): String = when (availability) {
        "AVAILABLE" -> free
        "BUSY" -> busy
        "OFFLINE" -> offDuty
        else -> availability
    }
}

internal val EnglishSignUpStrings = SignUpStrings(
    chooseTitle = "Who is this account for?",
    user = "User",
    userHint = "Scan slips and medicines, and find a hospital",
    hospital = "Hospital",
    hospitalHint = "List your hospital so patients can find it",
    driver = "Ambulance driver",
    driverHint = "List your ambulance and show when you are free",
    formTitle = "Fill in your details",
    userNote = "Your name is saved in your account. Your phone number and city stay on this phone.",
    reviewNote = "A reviewer checks these details before other people can see them.",
    fullName = "Full name",
    driverName = "Driver's full name",
    vehiclePlate = "Vehicle number plate",
    ambulanceType = "Type of ambulance",
    typeBasic = "Basic",
    typeAdvanced = "Advanced life support",
    typeNewborn = "Newborn",
    finish = "Finish sign-up",
    finishing = "Saving your details",
    finished = "Your account is ready.",
    yourHospital = "Your hospital",
    yourAmbulance = "Your ambulance",
    availabilityQuestion = "Can you take a call now?",
    availabilityNote = "People can see your ambulance while you are free and this app is open on your phone.",
    free = "Free",
    busy = "On a call",
    offDuty = "Off duty",
    availabilitySaved = "Your status was updated.",
    accountKind = { "Account for: $it" },
    change = "Change account type",
)

internal val NepaliSignUpStrings = SignUpStrings(
    chooseTitle = "यो खाता कसका लागि हो?",
    user = "प्रयोगकर्ता",
    userHint = "पर्चा र औषधि स्क्यान गर्न, अस्पताल खोज्न",
    hospital = "अस्पताल",
    hospitalHint = "बिरामीले भेट्न अस्पताल सूचीमा राख्न",
    driver = "एम्बुलेन्स चालक",
    driverHint = "एम्बुलेन्स सूचीमा राख्न र खाली भएको देखाउन",
    formTitle = "आफ्नो विवरण भर्नुहोस्",
    userNote = "तपाईंको नाम खातामा सेभ हुन्छ। फोन नम्बर र सहर यही फोनमा मात्र रहन्छ।",
    reviewNote = "अरूले देख्नुअघि समीक्षकले यो विवरण जाँच्छन्।",
    fullName = "पूरा नाम",
    driverName = "चालकको पूरा नाम",
    vehiclePlate = "गाडीको नम्बर प्लेट",
    ambulanceType = "एम्बुलेन्सको प्रकार",
    typeBasic = "साधारण",
    typeAdvanced = "उन्नत जीवनरक्षा",
    typeNewborn = "नवजात शिशु",
    finish = "दर्ता पूरा गर्नुहोस्",
    finishing = "विवरण सेभ हुँदै",
    finished = "तपाईंको खाता तयार छ।",
    yourHospital = "तपाईंको अस्पताल",
    yourAmbulance = "तपाईंको एम्बुलेन्स",
    availabilityQuestion = "अहिले कल लिन सक्नुहुन्छ?",
    availabilityNote = "तपाईं खाली हुँदा र यो एप खुला हुँदा मात्र अरूले तपाईंको एम्बुलेन्स देख्छन्।",
    free = "खाली",
    busy = "कलमा",
    offDuty = "ड्युटीमा छैन",
    availabilitySaved = "तपाईंको अवस्था अद्यावधिक भयो।",
    accountKind = { "खाताको प्रकार: $it" },
    change = "खाताको प्रकार बदल्नुहोस्",
)
