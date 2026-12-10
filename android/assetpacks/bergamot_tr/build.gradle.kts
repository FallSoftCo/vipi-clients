plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_tr")
    dynamicDelivery { deliveryType.set("on-demand") }
}
