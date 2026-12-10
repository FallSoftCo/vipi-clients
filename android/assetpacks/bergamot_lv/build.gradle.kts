plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_lv")
    dynamicDelivery { deliveryType.set("on-demand") }
}
