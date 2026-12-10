plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ar")
    dynamicDelivery { deliveryType.set("on-demand") }
}
