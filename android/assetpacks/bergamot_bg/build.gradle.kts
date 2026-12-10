plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_bg")
    dynamicDelivery { deliveryType.set("on-demand") }
}
