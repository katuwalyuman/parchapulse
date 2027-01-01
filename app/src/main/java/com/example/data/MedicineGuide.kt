package com.example.data

/** What one active ingredient is mainly used for, in plain words. */
data class MedicineUse(val ingredient: String, val english: String, val nepali: String)

/**
 * A fixed list of what common medicines are mainly used for. It works offline.
 *
 * The scanning model is never asked for a use: in testing it gave a confident wrong one
 * (serratiopeptidase for a bowel infection). A medicine that is not listed gets no use at all.
 * Names must match as whole words, because near-matches between medicine names are dangerous.
 *
 * This is general information. It holds no doses, and a pharmacist should review it before the app
 * is published.
 */
object MedicineGuide {

    fun usesOf(medicine: PrescriptionMedicine): List<MedicineUse> {
        val brand = medicine.pack?.brand.orEmpty()
        return listOf(medicine.activeIngredient, medicine.name, brand, ingredientsOfBrand("$brand ${medicine.name}"))
            .firstNotNullOfOrNull { text -> usesIn(text).ifEmpty { null } }
            .orEmpty()
    }

    /** Uses of every listed ingredient named in [text], in the order they are written. */
    fun usesIn(text: String): List<MedicineUse> {
        val written = " ${medicineWords(text)} "
        if (written.isBlank()) return emptyList()
        return entries
            .mapNotNull { (key, use) -> written.indexOf(" $key ").takeIf { it >= 0 }?.let { it to use } }
            .sortedBy { it.first }
            .map { it.second }
            .distinctBy { it.ingredient }
    }

    /** "Ibuprofen + Paracetamol" for a text with "Flexon" in it, or "" when no listed brand is there. */
    fun ingredientsOfBrand(text: String): String = brandLine(text)?.substringAfter('=').orEmpty()

    /** The first listed brand named in [text], or "". */
    fun brandIn(text: String): String = brandLine(text)?.substringBefore('=').orEmpty()

    private fun brandLine(text: String): String? {
        val written = " ${medicineWords(text)} "
        return brands.firstOrNull { (brand, _) -> written.contains(" $brand ") }?.second
    }

    /** Each brand as [medicineWords] writes it, with its line from the list. */
    private val brands: List<Pair<String, String>> by lazy {
        """
        Pan D=Pantoprazole + Domperidone
        Pantop D=Pantoprazole + Domperidone
        Pantop=Pantoprazole
        Omez=Omeprazole
        Aciloc=Ranitidine
        Rantac=Ranitidine
        Cetamol=Paracetamol
        Niko=Paracetamol
        Crocin=Paracetamol
        Calpol=Paracetamol
        Dolo=Paracetamol
        Flexon=Ibuprofen + Paracetamol
        Combiflam=Ibuprofen + Paracetamol
        Brufen=Ibuprofen
        Voveran=Diclofenac
        Zerodol=Aceclofenac
        Ultracet=Tramadol + Paracetamol
        Ecosprin=Aspirin
        Buscopan=Hyoscine butylbromide
        Augmentin=Amoxicillin + Clavulanic acid
        Moxclav=Amoxicillin + Clavulanic acid
        Azithral=Azithromycin
        Taxim O=Cefixime
        Zifi=Cefixime
        Ciplox=Ciprofloxacin
        Flagyl=Metronidazole
        Metrogyl=Metronidazole
        Zentel=Albendazole
        Okacet=Cetirizine
        Cetzine=Cetirizine
        Allegra=Fexofenadine
        Montair LC=Montelukast + Levocetirizine
        Montair=Montelukast
        Asthalin=Salbutamol
        Glycomet=Metformin
        Amaryl=Glimepiride
        Thyronorm=Levothyroxine
        Eltroxin=Levothyroxine
        Telma=Telmisartan
        Losar=Losartan
        Atorva=Atorvastatin
        Lasix=Furosemide
        Emeset=Ondansetron
        Perinorm=Metoclopramide
        Stemetil=Prochlorperazine
        Betnovate=Betamethasone
        Jeevan Jal=Oral rehydration salts
        Limcee=Vitamin C
        Betadine=Povidone iodine
        """.trimIndent().lines().map { line -> medicineWords(line.substringBefore('=')) to line }
    }

    /** Written form in the guide to its use. Longer names come first so that they win a tie. */
    private val entries: List<Pair<String, MedicineUse>> by lazy {
        groups.flatMap { (names, english, nepali) ->
            names.split(", ").flatMap { name ->
                val spellings = name.split("=")
                val use = MedicineUse(spellings.first(), english, nepali)
                spellings.map { medicineWords(it) to use }
            }
        }.sortedByDescending { it.first.length }
    }

    /** Ingredients that share a use, then the use in English and Nepali. "=" joins other spellings. */
    private val groups: List<Triple<String, String, String>> = listOf(
        // Pain, fever and swelling
        Triple("Paracetamol=Acetaminophen", "Fever and mild to moderate pain, such as headache, toothache and body ache.", "ज्वरो र हल्कादेखि मध्यम दुखाइ, जस्तै टाउको, दाँत वा शरीर दुखेको।"),
        Triple("Ibuprofen, Naproxen", "Pain, swelling and fever, such as muscle, joint, tooth and period pain.", "दुखाइ, सुन्निनु र ज्वरो, जस्तै मांसपेशी, जोर्नी, दाँत र महिनावारीको दुखाइ।"),
        Triple("Diclofenac, Aceclofenac, Etoricoxib", "Pain and swelling in joints, muscles and the back, such as in arthritis.", "जोर्नी, मांसपेशी र ढाडको दुखाइ तथा सुन्निने समस्या, जस्तै बाथ।"),
        Triple("Nimesulide", "Short-term relief of sudden pain and period pain.", "अचानक हुने दुखाइ र महिनावारीको दुखाइमा छोटो समयको राहत।"),
        Triple("Mefenamic acid", "Period pain and other mild to moderate pain.", "महिनावारीको दुखाइ र अन्य हल्कादेखि मध्यम दुखाइ।"),
        Triple("Ketorolac", "Short-term relief of moderate to severe pain.", "मध्यमदेखि कडा दुखाइमा छोटो समयको राहत।"),
        Triple("Tramadol", "Moderate to severe pain.", "मध्यमदेखि कडा दुखाइ।"),
        Triple("Aspirin=Acetylsalicylic acid", "In low strength, helping to prevent blood clots, heart attack and stroke. In higher strength, pain and fever.", "कम मात्राको चक्की: रगत जम्न, हृदयाघात र मस्तिष्कघात रोक्न मद्दत। बढी मात्राको चक्की: दुखाइ र ज्वरो।"),
        Triple("Serratiopeptidase, Trypsin Chymotrypsin", "Swelling after an injury or operation.", "चोटपटक वा शल्यक्रियापछि सुन्निएको।"),
        Triple("Colchicine", "Sudden attacks of gout.", "युरिक एसिडका कारण जोर्नी अचानक दुख्ने समस्या (गाउट)।"),
        Triple("Allopurinol, Febuxostat", "Lowering uric acid to prevent gout.", "युरिक एसिड घटाएर गाउट रोक्न।"),
        Triple("Thiocolchicoside, Tizanidine, Baclofen, Chlorzoxazone", "Tight or cramping muscles.", "मांसपेशी कडा हुने वा बाउँडिने समस्या।"),

        // Stomach and bowel
        Triple("Pantoprazole, Omeprazole, Esomeprazole, Rabeprazole, Lansoprazole, Ranitidine, Famotidine", "Too much stomach acid: heartburn, acid reflux and stomach ulcers.", "पेटमा बढी अम्ल: छाती पोल्ने, अमिलो पानी आउने र पेटको घाउ (अल्सर)।"),
        Triple("Magnesium hydroxide, Aluminium hydroxide=Aluminum hydroxide, Magaldrate", "Heartburn and indigestion.", "छाती पोल्ने र अपच।"),
        Triple("Simethicone=Simeticone", "Gas and bloating.", "पेटमा ग्यास भरिने र पेट फुल्ने।"),
        Triple("Sucralfate", "Ulcers in the stomach and upper bowel.", "पेट र सानो आन्द्राको माथिल्लो भागको घाउ (अल्सर)।"),
        Triple("Domperidone, Metoclopramide, Ondansetron", "Nausea and vomiting.", "वाकवाकी र बान्ता।"),
        Triple("Prochlorperazine", "Nausea, vomiting and dizziness.", "वाकवाकी, बान्ता र रिँगटा।"),
        Triple("Hyoscine butylbromide=Hyoscine, Dicyclomine=Dicycloverine, Drotaverine", "Cramps in the stomach and bowel.", "पेट र आन्द्रा बटारिने दुखाइ।"),
        Triple("Loperamide", "Short-term relief of sudden diarrhoea in adults.", "वयस्कमा अचानक लागेको पखालामा छोटो समयको राहत।"),
        Triple("Oral rehydration salts=ORS", "Replacing water and salts lost through diarrhoea or vomiting.", "पखाला वा बान्ताले घटेको पानी र नुन पूर्ति गर्न।"),
        Triple("Zinc sulphate=Zinc sulfate=Zinc acetate=Zinc gluconate", "Diarrhoea in children, along with rehydration salts, and low zinc.", "बालबालिकाको पखालामा जीवनजलसँगै, र जिंकको कमी।"),
        Triple("Lactulose, Bisacodyl, Ispaghula=Psyllium", "Constipation.", "कब्जियत।"),

        // Infections
        Triple("Amoxicillin=Amoxycillin", "Bacterial infections, such as of the chest, throat, ear, teeth and urine.", "ब्याक्टेरियाको संक्रमण, जस्तै छाती, घाँटी, कान, दाँत र पिसाबको।"),
        Triple("Clavulanic acid=Clavulanate", "Helps amoxicillin work on bacteria that resist it.", "एमोक्सिसिलिनले काम नगर्ने ब्याक्टेरियामा असर गर्न मद्दत।"),
        Triple("Azithromycin, Clarithromycin, Erythromycin", "Bacterial infections, such as of the chest, throat, ear and skin.", "ब्याक्टेरियाको संक्रमण, जस्तै छाती, घाँटी, कान र छालाको।"),
        Triple("Cefixime", "Bacterial infections, such as of the chest, throat, ear and urine, and typhoid.", "ब्याक्टेरियाको संक्रमण, जस्तै छाती, घाँटी, कान र पिसाबको, तथा टाइफाइड।"),
        Triple("Cefpodoxime, Cefuroxime, Cefalexin=Cephalexin, Cefadroxil", "Bacterial infections, such as of the chest, throat, skin and urine.", "ब्याक्टेरियाको संक्रमण, जस्तै छाती, घाँटी, छाला र पिसाबको।"),
        Triple("Ceftriaxone", "Serious bacterial infections. It is given by injection.", "ब्याक्टेरियाको गम्भीर संक्रमण। यो सुईबाट दिइन्छ।"),
        Triple("Ciprofloxacin, Ofloxacin", "Bacterial infections, such as of the urine and bowel. Eye or ear drops treat infections there.", "ब्याक्टेरियाको संक्रमण, जस्तै पिसाब र आन्द्राको। थोपा भने आँखा वा कानको संक्रमणमा।"),
        Triple("Levofloxacin, Moxifloxacin", "Bacterial infections, such as of the chest and sinuses. Eye drops treat eye infections.", "ब्याक्टेरियाको संक्रमण, जस्तै छाती र पिनासको। आँखाको थोपा भने आँखाको संक्रमणमा।"),
        Triple("Norfloxacin, Nitrofurantoin", "Urine infections.", "पिसाबको संक्रमण।"),
        Triple("Sulfamethoxazole=Sulphamethoxazole, Trimethoprim", "Bacterial infections, such as of the urine and chest.", "ब्याक्टेरियाको संक्रमण, जस्तै पिसाब र छातीको।"),
        Triple("Metronidazole, Tinidazole, Ornidazole, Secnidazole", "Infections by certain bacteria and parasites, such as of the bowel, gums and vagina.", "केही ब्याक्टेरिया र परजीवीको संक्रमण, जस्तै आन्द्रा, गिजा र योनिको।"),
        Triple("Doxycycline", "Bacterial infections, such as of the chest and skin, and acne.", "ब्याक्टेरियाको संक्रमण, जस्तै छाती र छालाको, तथा डन्डीफोर।"),
        Triple("Cloxacillin, Flucloxacillin", "Bacterial infections of the skin and wounds.", "छाला र घाउको ब्याक्टेरियाको संक्रमण।"),
        Triple("Clindamycin", "Bacterial infections, such as of the skin and teeth. The gel treats acne.", "ब्याक्टेरियाको संक्रमण, जस्तै छाला र दाँतको। जेल भने डन्डीफोरमा।"),
        Triple("Rifampicin=Rifampin, Isoniazid, Pyrazinamide, Ethambutol", "Tuberculosis (TB).", "क्षयरोग (टिबी)।"),
        Triple("Albendazole, Mebendazole", "Worm infections.", "जुकाको संक्रमण।"),
        Triple("Ivermectin", "Some parasite infections, such as scabies and threadworm.", "केही परजीवीको संक्रमण, जस्तै लुतो र केही जुका।"),
        Triple("Fluconazole, Clotrimazole, Itraconazole, Ketoconazole, Terbinafine, Miconazole", "Fungal infections, such as thrush and ringworm.", "ढुसीको संक्रमण, जस्तै दाद।"),
        Triple("Aciclovir=Acyclovir", "Cold sores, shingles, chickenpox and genital herpes.", "हर्पिस, जनै खटिरा र ठेउला।"),
        Triple("Chloroquine", "Malaria.", "औलो।"),
        Triple("Hydroxychloroquine", "Rheumatoid arthritis, lupus and malaria.", "बाथ, लुपस र औलो।"),

        // Allergy, nose and chest
        Triple("Cetirizine, Levocetirizine, Loratadine, Desloratadine, Fexofenadine, Chlorpheniramine=Chlorphenamine", "Allergies, such as a runny nose, sneezing, itching and hives.", "एलर्जी, जस्तै नाकबाट पानी बग्ने, हाच्छिउँ, चिलाउने र डाबर आउने।"),
        Triple("Promethazine", "Allergies, travel sickness and nausea.", "एलर्जी, यात्रामा वाकवाकी र बान्ता।"),
        Triple("Montelukast", "Preventing asthma symptoms and easing an allergic runny nose.", "दमका लक्षण रोक्न र एलर्जीले नाक बग्ने समस्या घटाउन।"),
        Triple("Salbutamol=Albuterol, Levosalbutamol=Levalbuterol", "Quick relief of wheezing and a tight chest in asthma and COPD.", "दम र सीओपीडीमा सास घ्यारघ्यार हुने र छाती कसिने समस्यामा छिटो राहत।"),
        Triple("Theophylline, Etofylline, Doxofylline", "Wheezing and breathlessness in asthma and COPD.", "दम र सीओपीडीमा सास घ्यारघ्यार हुने र सास फेर्न गाह्रो हुने।"),
        Triple("Budesonide, Fluticasone, Beclometasone=Beclomethasone", "Preventing asthma symptoms (inhaler) or easing a nose allergy (spray).", "दमका लक्षण रोक्न (इन्हेलर) वा नाकको एलर्जी घटाउन (स्प्रे)।"),
        Triple("Ambroxol, Bromhexine, Guaifenesin=Guaiphenesin, Acetylcysteine", "Loosening thick phlegm in a cough.", "खोकीमा बाक्लो खकार पातलो बनाउन।"),
        Triple("Dextromethorphan", "Dry cough.", "सुक्खा खोकी।"),
        Triple("Phenylephrine, Pseudoephedrine, Xylometazoline, Oxymetazoline", "Short-term relief of a blocked nose.", "बन्द नाकमा छोटो समयको राहत।"),
        Triple("Prednisolone, Methylprednisolone, Dexamethasone, Deflazacort", "Inflammation and severe allergy, such as in asthma attacks, arthritis and skin disease.", "सुन्निने समस्या र कडा एलर्जी, जस्तै दमको आक्रमण, बाथ र छालाको रोग।"),

        // Heart, blood pressure and blood
        Triple("Amlodipine, Cilnidipine, Nifedipine", "High blood pressure. Some are also used for chest pain from the heart (angina).", "उच्च रक्तचाप। कुनै-कुनै मुटुका कारण छाती दुख्दा (एन्जाइना) पनि।"),
        Triple("Losartan, Telmisartan, Olmesartan, Valsartan", "High blood pressure.", "उच्च रक्तचाप।"),
        Triple("Enalapril, Ramipril, Lisinopril", "High blood pressure and heart failure.", "उच्च रक्तचाप र मुटु कमजोर हुने समस्या।"),
        Triple("Atenolol, Metoprolol, Bisoprolol, Carvedilol, Nebivolol", "High blood pressure and some heart problems.", "उच्च रक्तचाप र मुटुका केही समस्या।"),
        Triple("Propranolol", "High blood pressure, fast heartbeat, shaking and preventing migraine.", "उच्च रक्तचाप, मुटुको छिटो धड्कन, हात काँप्ने र माइग्रेन रोक्न।"),
        Triple("Hydrochlorothiazide, Chlortalidone=Chlorthalidone, Indapamide", "High blood pressure. Some also ease swelling from extra body water.", "उच्च रक्तचाप। कुनै-कुनैले शरीरमा पानी जमेर सुन्निएको पनि घटाउँछ।"),
        Triple("Furosemide=Frusemide, Torasemide=Torsemide", "Swelling from extra body water in heart, kidney or liver disease.", "मुटु, मिर्गौला वा कलेजोको रोगमा पानी जमेर सुन्निएको।"),
        Triple("Spironolactone", "Heart failure, swelling from extra body water, and high blood pressure.", "मुटु कमजोर हुने समस्या, पानी जमेर सुन्निएको र उच्च रक्तचाप।"),
        Triple("Atorvastatin, Rosuvastatin, Simvastatin", "High cholesterol, and lowering the risk of heart attack and stroke.", "बढी कोलेस्टेरोल, र हृदयाघात तथा मस्तिष्कघातको जोखिम घटाउन।"),
        Triple("Fenofibrate", "High blood fats (triglycerides).", "रगतमा बढी बोसो (ट्राइग्लिसराइड)।"),
        Triple("Clopidogrel", "Preventing blood clots after a heart attack, stroke or stent.", "हृदयाघात, मस्तिष्कघात वा स्टेन्टपछि रगत जम्न रोक्न।"),
        Triple("Warfarin, Rivaroxaban, Apixaban", "Preventing and treating blood clots.", "रगत जम्न रोक्न र जमेको रगतको उपचार।"),
        Triple("Digoxin", "Heart failure and an irregular heartbeat.", "मुटु कमजोर हुने समस्या र मुटुको अनियमित धड्कन।"),
        Triple("Isosorbide, Nitroglycerin=Glyceryl trinitrate", "Chest pain from the heart (angina).", "मुटुका कारण छाती दुख्ने समस्या (एन्जाइना)।"),
        Triple("Tranexamic acid", "Heavy bleeding, such as heavy periods.", "बढी रगत बग्ने समस्या, जस्तै महिनावारीमा।"),

        // Diabetes and thyroid
        Triple("Metformin, Glimepiride, Gliclazide, Glipizide, Glibenclamide, Sitagliptin, Vildagliptin, Linagliptin, Teneligliptin, Dapagliflozin, Empagliflozin, Pioglitazone, Voglibose", "Type 2 diabetes, to lower blood sugar.", "टाइप २ मधुमेहमा रगतको चिनी घटाउन।"),
        Triple("Insulin", "Diabetes, to lower blood sugar.", "मधुमेहमा रगतको चिनी घटाउन।"),
        Triple("Levothyroxine=Thyroxine", "An underactive thyroid.", "थाइराइडले कम काम गर्ने समस्या।"),
        Triple("Carbimazole, Methimazole=Thiamazole", "An overactive thyroid.", "थाइराइडले बढी काम गर्ने समस्या।"),

        // Nerves and mind
        Triple("Amitriptyline", "Depression, nerve pain and preventing migraine.", "डिप्रेसन, नसाको दुखाइ र माइग्रेन रोक्न।"),
        Triple("Sertraline, Fluoxetine, Escitalopram, Citalopram, Paroxetine", "Depression and anxiety disorders.", "डिप्रेसन र चिन्ताको रोग।"),
        Triple("Alprazolam, Lorazepam", "Short-term relief of severe anxiety.", "कडा चिन्तामा छोटो समयको राहत।"),
        Triple("Clonazepam", "Seizures (epilepsy) and panic attacks.", "छारेरोग र अचानक आउने कडा डर (प्यानिक)।"),
        Triple("Diazepam", "Severe anxiety, muscle spasm and seizures, for a short time.", "कडा चिन्ता, मांसपेशी बाउँडिने र छारे आउँदा, छोटो समयका लागि।"),
        Triple("Gabapentin, Pregabalin", "Nerve pain and some kinds of epilepsy.", "नसाको दुखाइ र केही प्रकारको छारेरोग।"),
        Triple("Carbamazepine, Phenytoin, Sodium valproate=Valproic acid=Valproate=Divalproex, Levetiracetam, Phenobarbital=Phenobarbitone, Lamotrigine", "Epilepsy, to prevent seizures.", "छारेरोगमा छारे आउन रोक्न।"),
        Triple("Olanzapine, Risperidone, Quetiapine, Aripiprazole", "Schizophrenia and bipolar disorder.", "स्किजोफ्रेनिया र बाइपोलर रोग।"),
        Triple("Flunarizine", "Preventing migraine.", "माइग्रेन रोक्न।"),
        Triple("Sumatriptan", "Migraine attacks.", "माइग्रेनको आक्रमण।"),
        Triple("Cinnarizine", "Dizziness, spinning (vertigo) and travel sickness.", "रिँगटा र यात्रामा वाकवाकी।"),
        Triple("Betahistine", "Spinning (vertigo) and ringing ears in Ménière's disease.", "मेनियर रोगमा रिँगटा र कान बज्ने समस्या।"),
        Triple("Levodopa", "Parkinson's disease.", "पार्किन्सन रोग।"),

        // Urinary tract and women's health
        Triple("Tamsulosin", "Trouble passing urine from an enlarged prostate.", "प्रोस्टेट बढेर पिसाब फेर्न गाह्रो हुने समस्या।"),
        Triple("Norethisterone", "Heavy, painful or irregular periods.", "बढी रगत बग्ने, दुख्ने वा अनियमित महिनावारी।"),
        Triple("Levonorgestrel, Ethinylestradiol=Ethinyl estradiol", "Preventing pregnancy.", "गर्भ रोक्न।"),

        // Vitamins and minerals
        Triple("Iron=Ferrous", "Low iron and the anaemia it causes.", "आइरनको कमी र त्यसले हुने रक्तअल्पता।"),
        Triple("Folic acid", "Low folic acid, and before and during pregnancy.", "फोलिक एसिडको कमी, र गर्भवती हुनुअघि तथा गर्भावस्थामा।"),
        Triple("Calcium carbonate, Calcium citrate", "Low calcium and weak bones.", "क्याल्सियमको कमी र कमजोर हड्डी।"),
        Triple("Vitamin D3=Vitamin D=Cholecalciferol=Colecalciferol=Calcitriol", "Low vitamin D and weak bones.", "भिटामिन डीको कमी र कमजोर हड्डी।"),
        Triple("Vitamin C=Ascorbic acid", "Low vitamin C.", "भिटामिन सीको कमी।"),
        Triple("Vitamin B12=Methylcobalamin=Mecobalamin=Cyanocobalamin", "Low vitamin B12 and the nerve problems it causes.", "भिटामिन बी१२ को कमी र त्यसले हुने नसाको समस्या।"),
        Triple("Vitamin B complex=B complex=Thiamine=Pyridoxine", "Low B vitamins.", "भिटामिन बीको कमी।"),
        Triple("Vitamin A", "Low vitamin A.", "भिटामिन एको कमी।"),
        Triple("Multivitamin=Multivitamins", "Low vitamins when food does not give enough.", "खानाबाट नपुगेका भिटामिन पूर्ति गर्न।"),

        // Skin and eyes
        Triple("Povidone iodine, Chlorhexidine", "Cleaning skin and wounds to prevent infection.", "संक्रमण रोक्न छाला र घाउ सफा गर्न।"),
        Triple("Mupirocin, Fusidic acid", "Bacterial skin infections.", "छालामा ब्याक्टेरियाको संक्रमण।"),
        Triple("Silver sulfadiazine=Silver sulphadiazine", "Preventing infection in burns.", "पोलेको घाउमा संक्रमण रोक्न।"),
        Triple("Permethrin", "Scabies and head lice.", "लुतो र जुम्रा।"),
        Triple("Betamethasone, Clobetasol, Mometasone, Hydrocortisone", "Red, itchy skin, such as eczema, when used as a cream.", "क्रिमका रूपमा: रातो र चिलाउने छाला, जस्तै एक्जिमा।"),
        Triple("Calamine", "Itchy or irritated skin.", "चिलाउने वा पोल्ने छाला।"),
        Triple("Chloramphenicol, Tobramycin", "Bacterial eye infections, when used as drops or ointment.", "थोपा वा मलमका रूपमा: आँखामा ब्याक्टेरियाको संक्रमण।"),
        Triple("Carboxymethylcellulose=Carmellose", "Dry eyes.", "सुक्खा आँखा।"),
        Triple("Timolol, Latanoprost", "High pressure in the eye (glaucoma).", "आँखाको बढी चाप (जलबिन्दु)।"),
    )
}

/** Lower-cases, splits "500mg" into "500 mg", and turns punctuation into single spaces. */
internal fun medicineWords(text: String): String = text.lowercase()
    .replace(Regex("(?<=\\d)(?=\\p{L})|(?<=\\p{L})(?=\\d)"), " ")
    // Keep decimal points: 2.5 must never match 25 or a separate 2 and 5.
    .replace(Regex("(?<!\\d)\\.|\\.(?!\\d)|[^\\p{L}\\p{M}\\p{N}.]+"), " ")
    .trim()
    .replace(Regex("\\s+"), " ")
