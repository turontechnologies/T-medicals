/**
 * "/" sends people where they belong: their home screen if signed in, else /login.
 *
 * Author: Adedara Samuel
 */
import { HomeRedirect } from "@/components/tm/home-redirect";
import { StoreGate } from "@/components/tm/store-gate";

export default function HomePage() {
  return (
    <StoreGate>
      <HomeRedirect />
    </StoreGate>
  );
}
