import {setGlobalOptions} from "firebase-functions/v2";

setGlobalOptions({region: "asia-south1", maxInstances: 10});

export {checkCoupon, createListing, removeListing} from "./listings";
export {
  confirmOrder, confirmPayment, disputeOrder, razorpayWebhook, resolveDispute, startCheckout,
} from "./payments";
export {registerPayoutUpi} from "./payouts";
export {applyBrandPartner, approveBrandApplication} from "./brands";
export {deleteAccount} from "./account";
export {adminCreateListing, adminPurgeTestListings, adminRemoveListing} from "./admin";
export {aiSearch} from "./ai";
export {claimGifts, giftOrder} from "./gifts";
export {releaseExpiredReservations, settleHeldOrders} from "./scheduled";
