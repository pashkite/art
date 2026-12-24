package com.pashkite.artium.feature.practice

import kotlinx.serialization.Serializable

@Serializable
enum class TopWear(val labelKo: String) {
    NONE("없음"), SLEEVELESS("민소매"), TSHIRT("반팔 티"), SHIRT("셔츠"), SAILOR("세일러복"), SWEATER("스웨터"), HOODIE("후드티");

    /** Worn inside the waistband of trousers or a skirt. */
    internal val tucked get() = this == SHIRT || this == SAILOR || this == SLEEVELESS
}

@Serializable
enum class BottomWear(val labelKo: String) {
    NONE("없음"), SHORTS("반바지"), TROUSERS("긴바지"), WIDE("통바지"), PLEATED("주름치마"), SKIRT("치마"), LONG_SKIRT("긴 치마");

    internal val skirt get() = this == PLEATED || this == SKIRT || this == LONG_SKIRT
}

@Serializable
enum class OuterWear(val labelKo: String) { NONE("없음"), BLAZER("재킷"), COAT("코트") }

@Serializable
enum class LegWear(val labelKo: String) { TIGHTS("타이즈"), BARE("맨다리"), ANKLE_SOCKS("발목 양말"), KNEE_SOCKS("긴 양말") }

@Serializable
enum class ShoeWear(val labelKo: String) { NONE("없음"), SNEAKERS("운동화"), LOAFERS("구두"), BOOTS("부츠") }

@Serializable
enum class ClothColor(val labelKo: String, val rgb: Int) {
    WHITE("흰색", 0xF4F4F6), GREY("회색", 0xA9AEB8), BLACK("검정", 0x4A4D58), NAVY("남색", 0x4A5C88), BLUE("파랑", 0x6E94D0), SKY("하늘색", 0xB4D4EC),
    GREEN("초록", 0x7FA98A), YELLOW("노랑", 0xEBCF7A), BEIGE("베이지", 0xDCCBAE), BROWN("갈색", 0x94735C), RED("빨강", 0xC65F62), PINK("분홍", 0xEBB4C2), PURPLE("보라", 0xA48CC4),
}

/** What a figure wears over the plain suit (ADR-0032). */
@Serializable
data class Outfit(
    val top: TopWear = TopWear.NONE,
    val bottom: BottomWear = BottomWear.NONE,
    val outer: OuterWear = OuterWear.NONE,
    val legs: LegWear = LegWear.TIGHTS,
    val shoes: ShoeWear = ShoeWear.NONE,
    val topColor: ClothColor = ClothColor.WHITE,
    val bottomColor: ClothColor = ClothColor.NAVY,
    val outerColor: ClothColor = ClothColor.NAVY,
    val sockColor: ClothColor = ClothColor.WHITE,
    val shoeColor: ClothColor = ClothColor.BROWN,
) {
    /** How far the clothes stand off the skin where long hair lies on them. */
    internal val thicknessAtShoulders: Float get() = when {
        outer != OuterWear.NONE -> 0.026f
        top == TopWear.HOODIE -> 0.060f
        top == TopWear.SWEATER -> 0.016f
        top != TopWear.NONE -> 0.013f
        else -> 0f
    }

    /** The same clothes, whatever their colours. */
    internal fun cut() = Outfit(top, bottom, outer, legs, shoes)
}

enum class OutfitPreset(val labelKo: String, val outfit: Outfit) {
    SUIT("옷 없음 (몸만)", Outfit()),
    CASUAL("반팔과 바지", Outfit(TopWear.TSHIRT, BottomWear.TROUSERS, legs = LegWear.ANKLE_SOCKS, shoes = ShoeWear.SNEAKERS, bottomColor = ClothColor.BLUE, shoeColor = ClothColor.RED)),
    HOODIE("후드티와 통바지", Outfit(TopWear.HOODIE, BottomWear.WIDE, legs = LegWear.ANKLE_SOCKS, shoes = ShoeWear.SNEAKERS, topColor = ClothColor.YELLOW, bottomColor = ClothColor.BLACK, shoeColor = ClothColor.GREY)),
    SAILOR("세일러 교복", Outfit(TopWear.SAILOR, BottomWear.PLEATED, legs = LegWear.KNEE_SOCKS, shoes = ShoeWear.LOAFERS, sockColor = ClothColor.NAVY)),
    BLAZER_SKIRT("재킷 교복 (치마)", Outfit(TopWear.SHIRT, BottomWear.PLEATED, OuterWear.BLAZER, LegWear.KNEE_SOCKS, ShoeWear.LOAFERS, bottomColor = ClothColor.GREY, sockColor = ClothColor.BLACK)),
    BLAZER_TROUSERS("재킷 교복 (바지)", Outfit(TopWear.SHIRT, BottomWear.TROUSERS, OuterWear.BLAZER, LegWear.ANKLE_SOCKS, ShoeWear.LOAFERS, bottomColor = ClothColor.GREY)),
    KNIT("스웨터와 긴 치마", Outfit(TopWear.SWEATER, BottomWear.LONG_SKIRT, legs = LegWear.BARE, shoes = ShoeWear.BOOTS, topColor = ClothColor.PINK, bottomColor = ClothColor.BROWN, shoeColor = ClothColor.BLACK)),
    COAT("코트와 부츠", Outfit(TopWear.SWEATER, BottomWear.TROUSERS, OuterWear.COAT, LegWear.ANKLE_SOCKS, ShoeWear.BOOTS, bottomColor = ClothColor.BLACK, outerColor = ClothColor.BEIGE)),
    SPORT("운동복", Outfit(TopWear.SLEEVELESS, BottomWear.SHORTS, legs = LegWear.ANKLE_SOCKS, shoes = ShoeWear.SNEAKERS, topColor = ClothColor.SKY, shoeColor = ClothColor.BLUE)),
}
