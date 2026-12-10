plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_hu")
    dynamicDelivery { deliveryType.set("on-demand") }
}
