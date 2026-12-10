plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_no")
    dynamicDelivery { deliveryType.set("on-demand") }
}
