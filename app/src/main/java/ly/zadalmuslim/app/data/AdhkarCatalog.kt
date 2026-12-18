package ly.zadalmuslim.app.data

import ly.zadalmuslim.app.model.AdhkarCategory
import ly.zadalmuslim.app.model.AdhkarItem

object AdhkarCatalog {
    val morningAdhkar: List<AdhkarItem> = listOf(
        AdhkarItem(
            id = "m_kursi",
            category = AdhkarCategory.MORNING,
            title = "آية الكرسي",
            text = "اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ ۚ لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ ۚ لَهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ ۗ مَنْ ذَا الَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ ۚ وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ ۖ وَلَا يَئُودُهُ حِفْظُهُمَا ۚ وَهُوَ الْعَلِيُّ الْعَظِيمُ.",
            repeatCount = 1,
            reference = "سورة البقرة: 255"
        ),
        AdhkarItem(
            id = "m_muawwidhat",
            category = AdhkarCategory.MORNING,
            title = "الإخلاص والمعوذتان",
            text = "قراءة: ﴿قُلْ هُوَ اللَّهُ أَحَدٌ﴾، و﴿قُلْ أَعُوذُ بِرَبِّ الْفَلَقِ﴾، و﴿قُلْ أَعُوذُ بِرَبِّ النَّاسِ﴾.",
            repeatCount = 3,
            reference = "ثلاث مرات حين يصبح"
        ),
        AdhkarItem(
            id = "m_asbahna",
            category = AdhkarCategory.MORNING,
            title = "أصبحنا وأصبح الملك لله",
            text = "أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لَا إِلَٰهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَٰذَا الْيَوْمِ وَخَيْرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَٰذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ.",
            repeatCount = 1,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "m_sayyid",
            category = AdhkarCategory.MORNING,
            title = "سيد الاستغفار",
            text = "اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَٰهَ إِلَّا أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَىٰ عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لَا يَغْفِرُ الذُّنُوبَ إِلَّا أَنْتَ.",
            repeatCount = 1,
            reference = "صحيح البخاري"
        ),
        AdhkarItem(
            id = "m_bismillah",
            category = AdhkarCategory.MORNING,
            title = "بسم الله الذي لا يضر مع اسمه شيء",
            text = "بِسْمِ اللَّهِ الَّذِي لَا يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلَا فِي السَّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ.",
            repeatCount = 3,
            reference = "رواه أبو داود والترمذي"
        ),
        AdhkarItem(
            id = "m_raditu",
            category = AdhkarCategory.MORNING,
            title = "رضيت بالله رباً",
            text = "رَضِيتُ بِاللَّهِ رَبًّا، وَبِالْإِسْلَامِ دِينًا، وَبِمُحَمَّدٍ صَلَّى اللَّهُ عَلَيْهِ وَسَلَّمَ نَبِيًّا.",
            repeatCount = 3,
            reference = "رواه أحمد وأبو داود"
        ),
        AdhkarItem(
            id = "m_hasbi",
            category = AdhkarCategory.MORNING,
            title = "حسبي الله",
            text = "حَسْبِيَ اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ عَلَيْهِ تَوَكَّلْتُ وَهُوَ رَبُّ الْعَرْشِ الْعَظِيمِ.",
            repeatCount = 7,
            reference = "رواه أبو داود"
        ),
        AdhkarItem(
            id = "m_afiyah",
            category = AdhkarCategory.MORNING,
            title = "سؤال العافية",
            text = "اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالْآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي دِينِي وَدُنْيَايَ وَأَهْلِي وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي وَآمِنْ رَوْعَاتِي.",
            repeatCount = 1,
            reference = "رواه أبو داود وابن ماجه"
        ),
        AdhkarItem(
            id = "m_hayyu",
            category = AdhkarCategory.MORNING,
            title = "يا حي يا قيوم",
            text = "يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغِيثُ، أَصْلِحْ لِي شَأْنِي كُلَّهُ، وَلَا تَكِلْنِي إِلَىٰ نَفْسِي طَرْفَةَ عَيْنٍ.",
            repeatCount = 1,
            reference = "رواه النسائي والحاكم"
        ),
        AdhkarItem(
            id = "m_tasbih",
            category = AdhkarCategory.MORNING,
            title = "سبحان الله وبحمده",
            text = "سُبْحَانَ اللَّهِ وَبِحَمْدِهِ.",
            repeatCount = 100,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "m_bika_asbahna",
            category = AdhkarCategory.MORNING,
            title = "اللهم بك أصبحنا",
            text = "اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ.",
            repeatCount = 1,
            reference = "رواه الترمذي"
        ),
        AdhkarItem(
            id = "m_afini",
            category = AdhkarCategory.MORNING,
            title = "اللهم عافني في بدني",
            text = "اللَّهُمَّ عَافِنِي فِي بَدَنِي، اللَّهُمَّ عَافِنِي فِي سَمْعِي، اللَّهُمَّ عَافِنِي فِي بَصَرِي، لَا إِلَٰهَ إِلَّا أَنْتَ. اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْكُفْرِ وَالْفَقْرِ، وَأَعُوذُ بِكَ مِنْ عَذَابِ الْقَبْرِ، لَا إِلَٰهَ إِلَّا أَنْتَ.",
            repeatCount = 3,
            reference = "رواه أبو داود"
        ),
        AdhkarItem(
            id = "m_adada",
            category = AdhkarCategory.MORNING,
            title = "سبحان الله عدد خلقه",
            text = "سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ.",
            repeatCount = 3,
            reference = "صحيح مسلم"
        )
    )

    val eveningAdhkar: List<AdhkarItem> = listOf(
        AdhkarItem(
            id = "e_kursi",
            category = AdhkarCategory.EVENING,
            title = "آية الكرسي",
            text = "اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ ۚ لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ ۚ لَهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ ۗ مَنْ ذَا الَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ ۚ وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ ۖ وَلَا يَئُودُهُ حِفْظُهُمَا ۚ وَهُوَ الْعَلِيُّ الْعَظِيمُ.",
            repeatCount = 1,
            reference = "سورة البقرة: 255"
        ),
        AdhkarItem(
            id = "e_muawwidhat",
            category = AdhkarCategory.EVENING,
            title = "الإخلاص والمعوذتان",
            text = "قراءة: ﴿قُلْ هُوَ اللَّهُ أَحَدٌ﴾، و﴿قُلْ أَعُوذُ بِرَبِّ الْفَلَقِ﴾، و﴿قُلْ أَعُوذُ بِرَبِّ النَّاسِ﴾.",
            repeatCount = 3,
            reference = "ثلاث مرات حين يمسي"
        ),
        AdhkarItem(
            id = "e_amsayna",
            category = AdhkarCategory.EVENING,
            title = "أمسينا وأمسى الملك لله",
            text = "أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لَا إِلَٰهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَٰذِهِ اللَّيْلَةِ وَخَيْرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَٰذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا.",
            repeatCount = 1,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "e_sayyid",
            category = AdhkarCategory.EVENING,
            title = "سيد الاستغفار",
            text = "اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَٰهَ إِلَّا أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَىٰ عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لَا يَغْفِرُ الذُّنُوبَ إِلَّا أَنْتَ.",
            repeatCount = 1,
            reference = "صحيح البخاري"
        ),
        AdhkarItem(
            id = "e_kalimat",
            category = AdhkarCategory.EVENING,
            title = "أعوذ بكلمات الله التامات",
            text = "أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ.",
            repeatCount = 3,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "e_bismillah",
            category = AdhkarCategory.EVENING,
            title = "بسم الله الذي لا يضر مع اسمه شيء",
            text = "بِسْمِ اللَّهِ الَّذِي لَا يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلَا فِي السَّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ.",
            repeatCount = 3,
            reference = "رواه أبو داود والترمذي"
        ),
        AdhkarItem(
            id = "e_raditu",
            category = AdhkarCategory.EVENING,
            title = "رضيت بالله رباً",
            text = "رَضِيتُ بِاللَّهِ رَبًّا، وَبِالْإِسْلَامِ دِينًا، وَبِمُحَمَّدٍ صَلَّى اللَّهُ عَلَيْهِ وَسَلَّمَ نَبِيًّا.",
            repeatCount = 3,
            reference = "رواه أحمد وأبو داود"
        ),
        AdhkarItem(
            id = "e_hasbi",
            category = AdhkarCategory.EVENING,
            title = "حسبي الله",
            text = "حَسْبِيَ اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ عَلَيْهِ تَوَكَّلْتُ وَهُوَ رَبُّ الْعَرْشِ الْعَظِيمِ.",
            repeatCount = 7,
            reference = "رواه أبو داود"
        ),
        AdhkarItem(
            id = "e_bika_amsayna",
            category = AdhkarCategory.EVENING,
            title = "اللهم بك أمسينا",
            text = "اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ.",
            repeatCount = 1,
            reference = "رواه الترمذي"
        ),
        AdhkarItem(
            id = "e_tasbih",
            category = AdhkarCategory.EVENING,
            title = "سبحان الله وبحمده",
            text = "سُبْحَانَ اللَّهِ وَبِحَمْدِهِ.",
            repeatCount = 100,
            reference = "صحيح مسلم"
        )
    )

    val afterPrayerAdhkar: List<AdhkarItem> = listOf(
        AdhkarItem(
            id = "ap_istighfar",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "الاستغفار والسلام",
            text = "أَسْتَغْفِرُ اللَّهَ (ثلاثاً)، اللَّهُمَّ أَنْتَ السَّلَامُ وَمِنْكَ السَّلَامُ، تَبَارَكْتَ يَا ذَا الْجَلَالِ وَالْإِكْرَامِ.",
            repeatCount = 1,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "ap_tahlil",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "التهليل بعد السلام",
            text = "لَا إِلَٰهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ، اللَّهُمَّ لَا مَانِعَ لِمَا أَعْطَيْتَ، وَلَا مُعْطِيَ لِمَا مَنَعْتَ، وَلَا يَنْفَعُ ذَا الْجَدِّ مِنْكَ الْجَدُّ.",
            repeatCount = 1,
            reference = "متفق عليه"
        ),
        AdhkarItem(
            id = "ap_subhan",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "سبحان الله",
            text = "سُبْحَانَ اللَّهِ.",
            repeatCount = 33,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "ap_hamd",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "الحمد لله",
            text = "الْحَمْدُ لِلَّهِ.",
            repeatCount = 33,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "ap_akbar",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "الله أكبر",
            text = "اللَّهُ أَكْبَرُ.",
            repeatCount = 33,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "ap_khatm_100",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "تمام المئة",
            text = "لَا إِلَٰهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ.",
            repeatCount = 1,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "ap_kursi",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "آية الكرسي",
            text = "اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ ۚ لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ ۚ لَهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ ۗ مَنْ ذَا الَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ ۚ وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ ۖ وَلَا يَئُودُهُ حِفْظُهُمَا ۚ وَهُوَ الْعَلِيُّ الْعَظِيمُ.",
            repeatCount = 1,
            reference = "رواه النسائي (دبر كل صلاة)"
        ),
        AdhkarItem(
            id = "ap_ainni",
            category = AdhkarCategory.AFTER_PRAYER,
            title = "اللهم أعني على ذكرك",
            text = "اللَّهُمَّ أَعِنِّي عَلَىٰ ذِكْرِكَ، وَشُكْرِكَ، وَحُسْنِ عِبَادَتِكَ.",
            repeatCount = 1,
            reference = "رواه أبو داود والنسائي"
        )
    )

    val sleepAdhkar: List<AdhkarItem> = listOf(
        AdhkarItem(
            id = "s_bismika",
            category = AdhkarCategory.SLEEP,
            title = "باسمك اللهم أموت وأحيا",
            text = "بِاسْمِكَ اللَّهُمَّ أَمُوتُ وَأَحْيَا.",
            repeatCount = 1,
            reference = "صحيح البخاري"
        ),
        AdhkarItem(
            id = "s_bismika_rabbi",
            category = AdhkarCategory.SLEEP,
            title = "باسمك ربي وضعت جنبي",
            text = "بِاسْمِكَ رَبِّي وَضَعْتُ جَنْبِي، وَبِكَ أَرْفَعُهُ، فَإِنْ أَمْسَكْتَ نَفْسِي فَارْحَمْهَا، وَإِنْ أَرْسَلْتَهَا فَاحْفَظْهَا بِمَا تَحْفَظُ بِهِ عِبَادَكَ الصَّالِحِينَ.",
            repeatCount = 1,
            reference = "متفق عليه"
        ),
        AdhkarItem(
            id = "s_kursi",
            category = AdhkarCategory.SLEEP,
            title = "آية الكرسي",
            text = "اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ ۚ لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ ۚ لَهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ ۗ مَنْ ذَا الَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ ۚ يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ ۖ وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ ۚ وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ ۖ وَلَا يَئُودُهُ حِفْظُهُمَا ۚ وَهُوَ الْعَلِيُّ الْعَظِيمُ.",
            repeatCount = 1,
            reference = "صحيح البخاري"
        ),
        AdhkarItem(
            id = "s_muawwidhat",
            category = AdhkarCategory.SLEEP,
            title = "النفث بالمعوذات",
            text = "يجمع كفيه ثم ينفث فيهما ويقرأ: ﴿قُلْ هُوَ اللَّهُ أَحَدٌ﴾، و﴿قُلْ أَعُوذُ بِرَبِّ الْفَلَقِ﴾، و﴿قُلْ أَعُوذُ بِرَبِّ النَّاسِ﴾، ويمسح بهما ما استطاع من جسده.",
            repeatCount = 3,
            reference = "صحيح البخاري"
        ),
        AdhkarItem(
            id = "s_qini",
            category = AdhkarCategory.SLEEP,
            title = "اللهم قني عذابك",
            text = "اللَّهُمَّ قِنِي عَذَابَكَ يَوْمَ تَبْعَثُ عِبَادَكَ.",
            repeatCount = 3,
            reference = "رواه أبو داود والترمذي"
        ),
        AdhkarItem(
            id = "s_tasbih_33",
            category = AdhkarCategory.SLEEP,
            title = "التسبيح والتحميد",
            text = "سُبْحَانَ اللَّهِ (33)، وَالْحَمْدُ لِلَّهِ (33)، وَاللَّهُ أَكْبَرُ (34).",
            repeatCount = 1,
            reference = "متفق عليه"
        ),
        AdhkarItem(
            id = "s_aslamtu",
            category = AdhkarCategory.SLEEP,
            title = "دعاء تسليم النفس",
            text = "اللَّهُمَّ أَسْلَمْتُ نَفْسِي إِلَيْكَ، وَفَوَّضْتُ أَمْرِي إِلَيْكَ، وَوَجَّهْتُ وَجْهِي إِلَيْكَ، وَأَلْجَأْتُ ظَهْرِي إِلَيْكَ، رَغْبَةً وَرَهْبَةً إِلَيْكَ، لَا مَلْجَأَ وَلَا مَنْجَا مِنْكَ إِلَّا إِلَيْكَ، آمَنْتُ بِكِتَابِكَ الَّذِي أَنْزَلْتَ، وَبِنَبِيِّكَ الَّذِي أَرْسَلْتَ.",
            repeatCount = 1,
            reference = "متفق عليه"
        )
    )

    val propheticDuas: List<AdhkarItem> = listOf(
        AdhkarItem(
            id = "d_rabbana_atina",
            category = AdhkarCategory.DUAS,
            title = "جوامع الدعاء",
            text = "رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ.",
            repeatCount = 1,
            reference = "سورة البقرة: 201"
        ),
        AdhkarItem(
            id = "d_huda_tuqa",
            category = AdhkarCategory.DUAS,
            title = "الهدى والتقى والغنى",
            text = "اللَّهُمَّ إِنِّي أَسْأَلُكَ الْهُدَىٰ وَالتُّقَىٰ وَالْعَفَافَ وَالْغِنَىٰ.",
            repeatCount = 1,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "d_muqallib",
            category = AdhkarCategory.DUAS,
            title = "الثبات على الدين",
            text = "يَا مُقَلِّبَ الْقُلُوبِ ثَبِّتْ قَلْبِي عَلَىٰ دِينِكَ.",
            repeatCount = 3,
            reference = "رواه الترمذي"
        ),
        AdhkarItem(
            id = "d_yunus",
            category = AdhkarCategory.DUAS,
            title = "دعاء الكرب وتفريج الهم",
            text = "لَا إِلَٰهَ إِلَّا أَنْتَ سُبْحَانَكَ إِنِّي كُنْتُ مِنَ الظَّالِمِينَ.",
            repeatCount = 3,
            reference = "سورة الأنبياء: 87 • رواه الترمذي"
        ),
        AdhkarItem(
            id = "d_halal",
            category = AdhkarCategory.DUAS,
            title = "دعاء قضاء الدين والرزق الحلال",
            text = "اللَّهُمَّ اكْفِنِي بِحَلَالِكَ عَنْ حَرَامِكَ، وَأَغْنِنِي بِفَضْلِكَ عَمَّنْ سِوَاكَ.",
            repeatCount = 1,
            reference = "رواه الترمذي"
        ),
        AdhkarItem(
            id = "d_maghfirah",
            category = AdhkarCategory.DUAS,
            title = "طلب المغفرة والرحمة",
            text = "اللَّهُمَّ اغْفِرْ لِي، وَارْحَمْنِي، وَاهْدِنِي، وَعَافِنِي، وَارْزُقْنِي.",
            repeatCount = 1,
            reference = "صحيح مسلم"
        ),
        AdhkarItem(
            id = "d_walidayn",
            category = AdhkarCategory.DUAS,
            title = "الدعاء للوالدين",
            text = "رَّبِّ ارْحَمْهُمَا كَمَا رَبَّيَانِي صَغِيرًا.",
            repeatCount = 1,
            reference = "سورة الإسراء: 24"
        ),
        AdhkarItem(
            id = "d_salawat",
            category = AdhkarCategory.DUAS,
            title = "الصلاة على النبي ﷺ",
            text = "اللَّهُمَّ صَلِّ وَسَلِّمْ وَبَارِكْ عَلَىٰ نَبِيِّنَا مُحَمَّدٍ وَعَلَىٰ آلِهِ وَصَحْبِهِ أَجْمَعِينَ.",
            repeatCount = 10,
            reference = "فضل الصلاة على النبي ﷺ (خاصة يوم الجمعة)"
        )
    )

    fun itemsForCategory(category: AdhkarCategory): List<AdhkarItem> = when (category) {
        AdhkarCategory.MORNING -> morningAdhkar
        AdhkarCategory.EVENING -> eveningAdhkar
        AdhkarCategory.AFTER_PRAYER -> afterPrayerAdhkar
        AdhkarCategory.SLEEP -> sleepAdhkar
        AdhkarCategory.DUAS -> propheticDuas
        AdhkarCategory.TASBIH -> emptyList()
    }

    fun allTrackedItems(): List<AdhkarItem> =
        morningAdhkar + eveningAdhkar + afterPrayerAdhkar + sleepAdhkar + propheticDuas
}
